package com.bomerp;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Flujo HTTP autocontenido: seguridad, auditoría y módulos reales sobre H2.
 * Las integraciones de correo, SUNAT y Keycloak se sustituyen para impedir envíos externos.
 */
@SpringBootTest(properties={
    "spring.datasource.url=jdbc:h2:mem:flujo-http;MODE=Oracle;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "spring.jpa.properties.hibernate.default_schema=",
    "spring.sql.init.mode=never", "spring.mail.username=",
    "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:1/keys",
    "app.facturacion.modo=simulado"
})
@AutoConfigureMockMvc
@Transactional
class FlujoHttpAisladoTest {

    private static final String API = "/api/v1/admin";
    /** Usuario de la prueba: así sus filas del historial se distinguen de las de personas reales. */
    private static final String USUARIO = "prueba-http-aislada";

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transacciones;
    @Autowired private JwtAuthenticationConverter conversorDeRoles;

    @org.springframework.test.context.bean.override.mockito.MockitoBean
    private com.bomerp.notificaciones.notificacion.service.NotificadorCorreo correo;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    private com.bomerp.facturacion.ose.integration.OseClient sunat;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    private com.bomerp.seguridad.permisos.KeycloakAdminClient keycloak;

    private Long areaId;
    private Long clienteId;
    private Long categoriaId;
    /** Venta de la prueba: el intento sin token queda como "anónimo" y también hay que borrarlo. */
    private Long ventaDeLaPrueba;

    @BeforeEach
    void preparar() throws Exception {
        org.mockito.Mockito.when(sunat.ambiente()).thenReturn(com.bomerp.facturacion.comprobante.entity.Comprobante.AmbienteEmision.SIMULADO);
        clienteId = ((Number) JsonPath.read(ok("POST", API + "/clientes", """
                {"tipo":"PERSONA_NATURAL","dni":"87654321","nombreORazonSocial":"Cliente HTTP aislado"}
                """), "$.id")).longValue();
        categoriaId = ((Number) JsonPath.read(ok("POST", API + "/categorias", """
                {"nombre":"Categoría HTTP aislada","descripcion":"Prueba sin datos reales"}
                """), "$.id")).longValue();
        areaId = ((Number) JsonPath.read(ok("POST", API + "/areas-producto", """
                {"nombre":"Área HTTP aislada"}
                """), "$.id")).longValue();
    }

    /** El historial se guarda aparte (REQUIRES_NEW); se borra también aparte para no dejar rastro. */
    @AfterEach
    void limpiarAuditoria() {
        TransactionTemplate nueva = new TransactionTemplate(transacciones);
        nueva.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        nueva.executeWithoutResult(t -> {
            jdbc.update("DELETE FROM historial_cambios WHERE usuario = ?", USUARIO);
            // Bitácora H-5: sin token no hay usuario y la fila queda como "anónimo" sobre la venta de la prueba
            if (ventaDeLaPrueba != null) {
                jdbc.update("DELETE FROM historial_cambios WHERE usuario = 'anónimo' AND ruta = ?",
                        API + "/ventas/" + ventaDeLaPrueba + "/anular");
            }
        });
    }

    // ── Token simulado (ya validado): mismos claims que emite Keycloak ─────────────────────────

    /** Los roles se leen con el mismo conversor de la aplicación (SecurityConfig), no con uno de prueba. */
    private JwtRequestPostProcessor como(String rol) {
        return jwt().jwt(j -> j.subject(USUARIO).claim("preferred_username", USUARIO)
                        .claim("realm_access", Map.of("roles", List.of(rol))))
                .authorities(j -> conversorDeRoles.convert(j).getAuthorities());
    }

    private ResultActions enviar(String metodo, String url, String json, String rol) throws Exception {
        var peticion = switch (metodo) {
            case "POST" -> post(url);
            case "PATCH" -> patch(url);
            default -> get(url);
        };
        if (json != null) peticion.contentType(MediaType.APPLICATION_JSON).content(json);
        if (rol != null) peticion.with(como(rol));
        return mvc.perform(peticion);
    }

    private String ok(String metodo, String url, String json) throws Exception {
        return enviar(metodo, url, json, "ADMIN").andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString();
    }

    @Autowired private tools.jackson.databind.ObjectMapper mapper;

    private long emitirTrasRevision(long ventaId) throws Exception {
        assertThat(comprobantes.findByVentaIdAndReemplazadoFalse(ventaId)).isEmpty();
        String revision = ok("GET", API + "/facturacion/ventas/" + ventaId + "/revision", null);
        List<Map<String,Object>> lineas = JsonPath.read(revision, "$.lineas");
        String direccion = JsonPath.read(revision, "$.direccion");
        var confirmacion = Map.of("huella", JsonPath.read(revision, "$.huella"),
                "ambiente", JsonPath.read(revision, "$.ambiente"),
                "cliente", JsonPath.read(revision, "$.cliente"), "direccion", direccion == null ? "" : direccion,
                "lineas", lineas.stream().map(l -> Map.of("id",l.get("id"),"descripcion",l.get("descripcion"))).toList());
        String emitido = ok("POST", API + "/facturacion/emitir/" + ventaId, mapper.writeValueAsString(confirmacion));
        return ((Number) JsonPath.read(emitido, "$.id")).longValue();
    }

    private Long crearProducto(String nombre, String tipo, Integer stock) throws Exception {
        String json = ok("POST", API + "/productos", """
                {"nombre": "%s", "categoriaId": %d, "tipoProducto": "%s", "areaId": %d, "mantenimientoPreventivo": %s, "costoBase": 1000.00,
                 "margenPorcentaje": 20.00, "moneda": "SOLES", "stockActual": %s, "stockMinimo": 0,
                 "visibleEnCatalogo": false}""".formatted(nombre, categoriaId, tipo, areaId, "EQUIPO".equals(tipo), stock));
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private int stock(Long productoId) throws Exception {
        return JsonPath.read(ok("GET", API + "/productos/" + productoId, null), "$.stockActual");
    }

    private List<Map<String, Object>> visitasDeLaVenta(long ventaId) throws Exception {
        return JsonPath.read(ok("GET", API + "/mantenimientos?vista=TODOS&clienteId=" + clienteId, null),
                "$[?(@.ventaId == " + ventaId + ")]");
    }

    @Test
    void proformaVentaCobroMantenimientoYAnulacion() throws Exception {
        // 1. Catálogo: un equipo (sin stock, lleva mantenimiento) y un material con 10 unidades
        Long equipo = crearProducto("E2E split 12 000 BTU", "EQUIPO", null);
        Long material = crearProducto("E2E tubería de cobre 3/8", "MATERIAL", 10);

        // 2. Proforma con los dos, y el cliente la acepta
        String proforma = ok("POST", API + "/proformas", """
                {"clienteId": %d, "moneda": "SOLES", "diasVigencia": 15, "tipoCambio": 3.50,
                 "items": [{"productoId": %d, "cantidad": 1}, {"productoId": %d, "cantidad": 3}]}"""
                .formatted(clienteId, equipo, material));
        long proformaId = ((Number) JsonPath.read(proforma, "$.id")).longValue();
        assertThat((Boolean) JsonPath.read(proforma, "$.items[0].requiereMantenimiento")).isTrue();
        ok("POST", API + "/proformas/" + proformaId + "/aceptar", null);

        // 3. Venta a crédito desde la proforma, con la rutina del botón "Implementar rutinas de mantenimiento"
        String venta = ok("POST", API + "/ventas/desde-proforma/" + proformaId + "?tipoPago=CREDITO&diasCredito=30",
                """
                {"trabajoContratado":"SOLO_BIENES","clasificacionDetraccion":"NO_SUJETO","rutinaMantenimiento": {"frecuenciaMeses": 3, "visitas": 4, "primeraVisita": null},
                 "cuotas":[{"vencimiento":"%s","monto":2832.00},{"vencimiento":"%s","monto":2832.00}]}
                """.formatted(LocalDate.now().plusDays(30), LocalDate.now().plusDays(60)));
        long ventaId = ((Number) JsonPath.read(venta, "$.id")).longValue();
        ventaDeLaPrueba = ventaId;
        BigDecimal total = new BigDecimal(JsonPath.read(venta, "$.total").toString());
        assertThat((String) JsonPath.read(venta, "$.estado")).isEqualTo("REGISTRADA");
        assertThat((String) JsonPath.read(venta, "$.estadoPago")).isEqualTo("PENDIENTE");
        assertThat(stock(material)).as("el material se descuenta en la misma transacción").isEqualTo(7);
        List<String> estadoProforma = JsonPath.read(ok("GET", API + "/proformas/pagina?clienteId=" + clienteId + "&tamano=100", null),
                "$.contenido[?(@.id == " + proformaId + ")].estado");
        assertThat(estadoProforma).containsExactly("CONVERTIDA");

        String detalle = ok("GET", API + "/ventas/" + ventaId, null);
        String cuentas = ok("GET", API + "/cobranza/por-cobrar?clienteId=" + clienteId, null);
        assertThat((List<?>) JsonPath.read(cuentas, "$[0].cuotas")).hasSize(2);
        assertThat(new BigDecimal(JsonPath.read(detalle, "$.importeVigente").toString())).isEqualByComparingTo(total);

        // 4. Registrar no emite: se revisa y confirma explícitamente por HTTP.
        emitirTrasRevision(ventaId);
        String estados = ok("GET", API + "/facturacion/estados?ventaIds=" + ventaId, null);
        assertThat((String) JsonPath.read(estados, "$[0].comprobante.estado")).isEqualTo("PENDIENTE");

        // 5. Cuatro visitas ancladas a la primera fecha, incluso si febrero recorta el día.
        LocalDate hoy = LocalDate.now();
        assertThat(visitasDeLaVenta(ventaId)).extracting(m -> m.get("fechaProgramada").toString())
                .containsExactlyInAnyOrder(hoy.plusMonths(3).toString(), hoy.plusMonths(3).plusMonths(3).toString(),
                        hoy.plusMonths(3).plusMonths(6).toString(), hoy.plusMonths(3).plusMonths(9).toString());

        // 6. Listado paginado y agregado del servidor. Verificación cruzada (S14, Tabla 6 paso 4): el total que
        //    calcula el servidor sobre TODO el filtro es igual a sumar a mano las filas de todas las páginas.
        String pagina = ok("GET", API + "/ventas/pagina?clienteId=" + clienteId + "&tamano=5", null);
        int paginas = JsonPath.read(pagina, "$.ventas.totalPaginas");
        List<Number> montoSoles = JsonPath.read(pagina, "$.resumen[?(@.moneda == 'SOLES')].montoTotal");
        BigDecimal sumaManual = BigDecimal.ZERO;
        boolean ventaListada = false;
        for (int p = 0; p < paginas; p++) {
            String filas = ok("GET", API + "/ventas/pagina?clienteId=" + clienteId + "&tamano=5&pagina=" + p, null);
            List<Number> totales = JsonPath.read(filas, "$.ventas.contenido[?(@.estado == 'REGISTRADA' && @.moneda == 'SOLES')].total");
            for (Number t : totales) sumaManual = sumaManual.add(new BigDecimal(t.toString()));
            ventaListada |= !((List<?>) JsonPath.read(filas, "$.ventas.contenido[?(@.id == " + ventaId + ")]")).isEmpty();
        }
        assertThat(paginas).as("el filtro ocupa más de una página").isGreaterThanOrEqualTo(1);
        assertThat(ventaListada).isTrue();
        assertThat(new BigDecimal(montoSoles.get(0).toString())).isEqualByComparingTo(sumaManual);

        // 7. Cobranza: un abono parcial deja la venta pendiente; el resto la deja PAGADO
        BigDecimal parcial = total.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
        String cobro = """
                {"clienteId": %d, "moneda": "SOLES", "metodoPago": "EFECTIVO",
                 "abonos": [{"ventaId": %d, "monto": %s}]}""";
        ok("POST", API + "/cobranza/cobros", cobro.formatted(clienteId, ventaId, parcial));
        assertThat((List<?>) JsonPath.read(ok("GET", API + "/cobranza/por-cobrar?clienteId=" + clienteId, null),
                "$[?(@.ventaId == " + ventaId + ")]")).hasSize(1);
        ok("POST", API + "/cobranza/cobros", cobro.formatted(clienteId, ventaId, total.subtract(parcial)));
        assertThat((List<?>) JsonPath.read(ok("GET", API + "/cobranza/por-cobrar?clienteId=" + clienteId, null),
                "$[?(@.ventaId == " + ventaId + ")]")).as("saldo 0: ya no está por cobrar").isEmpty();

        String resumen = ok("GET", API + "/cobranza/ventas/" + ventaId + "/resumen-economico", null);
        assertThat(new BigDecimal(JsonPath.read(resumen, "$.dineroRecibidoJD").toString())).isEqualByComparingTo(total);
        assertThat(new BigDecimal(JsonPath.read(resumen, "$.saldoVenta").toString())).isZero();

        // 8. Seguridad: sin token 401; la asistente sin permiso no anula (403)
        String motivo = """
                {"motivo": "Prueba S14: el cliente desistió"}""";
        enviar("PATCH", API + "/ventas/" + ventaId + "/anular", motivo, null).andExpect(status().isUnauthorized());
        enviar("PATCH", API + "/ventas/" + ventaId + "/anular", motivo, "ASISTENTE").andExpect(status().isForbidden());
        // Sin motivo no se anula (auditoría M4)
        enviar("PATCH", API + "/ventas/" + ventaId + "/anular", "{}", "ADMIN").andExpect(status().isBadRequest());

        // 9. El ADMIN anula: vuelve el stock, se cancelan las visitas y queda una devolución por lo pagado
        String anulada = ok("PATCH", API + "/ventas/" + ventaId + "/anular", motivo);
        assertThat((String) JsonPath.read(anulada, "$.estado")).isEqualTo("ANULADA");
        // La venta guarda quién la anuló y por qué (auditoría M4)
        assertThat((String) JsonPath.read(anulada, "$.anuladoPor")).isEqualTo(USUARIO);
        assertThat((String) JsonPath.read(anulada, "$.motivoAnulacion")).isEqualTo("Prueba S14: el cliente desistió");
        assertThat(stock(material)).isEqualTo(10);
        assertThat(visitasDeLaVenta(ventaId)).extracting(m -> m.get("estado")).containsOnly("CANCELADO");
        List<Number> porDevolver = JsonPath.read(ok("GET", API + "/cobranza/devoluciones", null),
                "$[?(@.ventaId == " + ventaId + ")].monto");
        assertThat(new BigDecimal(porDevolver.get(0).toString())).isEqualByComparingTo(total);
        enviar("PATCH", API + "/ventas/" + ventaId + "/anular", motivo, "ADMIN").andExpect(status().isConflict());

        String resumenAnulado = ok("GET", API + "/cobranza/ventas/" + ventaId + "/resumen-economico", null);
        assertThat(new BigDecimal(JsonPath.read(resumenAnulado, "$.importeVigente").toString())).isZero();
        assertThat(new BigDecimal(JsonPath.read(resumenAnulado, "$.reembolsosPendientes").toString())).isEqualByComparingTo(total);
        org.mockito.Mockito.verifyNoInteractions(correo);
        org.mockito.Mockito.verify(sunat, org.mockito.Mockito.never()).emitir(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(sunat, org.mockito.Mockito.never()).emitirNotaCredito(org.mockito.ArgumentMatchers.any());

        // 10. Auditoría: quién hizo qué, sobre qué venta, incluidos los intentos rechazados
        List<String> acciones = jdbc.queryForList(
                "SELECT accion || ' | ' || resultado FROM historial_cambios WHERE usuario = ? ORDER BY id", String.class, USUARIO);
        assertThat(acciones).anySatisfy(a -> assertThat(a).contains("venta #" + ventaId).contains("EXITO"));
        assertThat(acciones).anySatisfy(a -> assertThat(a).contains("venta #" + ventaId).contains("DENEGADO"));
    }
    @Autowired private com.bomerp.facturacion.comprobante.repository.ComprobanteRepository comprobantes;

    @Test
    void contadoDevolucionParcialYReembolsoSinDuplicados() throws Exception {
        long material = crearProducto("Material devolución HTTP", "MATERIAL", 10);
        String venta = ok("POST", API + "/ventas/directa", """
                {"clienteId":%d,"moneda":"SOLES","tipoPago":"CONTADO","trabajoContratado":"SOLO_BIENES","clasificacionDetraccion":"NO_SUJETO",
                 "items":[{"productoId":%d,"cantidad":2}]}
                """.formatted(clienteId, material));
        long ventaId = ((Number) JsonPath.read(venta, "$.id")).longValue();
        ventaDeLaPrueba = ventaId;
        long comprobanteId = emitirTrasRevision(ventaId);
        long lineaId = ((Number) JsonPath.read(venta, "$.detalles[0].detalleId")).longValue();
        // Simula únicamente la aceptación externa; todo el recorrido de negocio usa las API.
        comprobantes.findById(comprobanteId).orElseThrow().setEstadoSunat(
                com.bomerp.facturacion.comprobante.entity.Comprobante.EstadoSunat.ACEPTADO);
        assertThat(stock(material)).isEqualTo(8);
        String url = API + "/facturacion/" + comprobanteId + "/devolucion-parcial";
        String solicitud = """
                {"solicitudId":"%s","motivo":"Cliente devuelve una unidad de prueba",
                 "lineas":[{"detalleVentaId":%d,"cantidad":1,"reingresarStock":true}]}
                """.formatted(java.util.UUID.randomUUID(), lineaId);
        String nota = ok("POST", url, solicitud);
        String repetida = ok("POST", url, solicitud);
        assertThat((Number) JsonPath.read(repetida, "$.id")).isEqualTo(JsonPath.read(nota, "$.id"));
        assertThat(stock(material)).as("el reintento no duplica el ingreso").isEqualTo(9);
        String detalle = ok("GET", API + "/ventas/" + ventaId, null);
        assertThat(new BigDecimal(JsonPath.read(detalle, "$.importeVigente").toString())).isEqualByComparingTo("1416.00");
        assertThat((Integer) JsonPath.read(detalle, "$.detalles[0].cantidadVigente")).isEqualTo(1);
        String listado = ok("GET", API + "/cobranza/devoluciones?clienteId=" + clienteId, null);
        long devolucionId = ((Number) JsonPath.read(listado, "$[0].id")).longValue();
        String resumenUrl = API + "/cobranza/ventas/" + ventaId + "/resumen-economico";
        String pendiente = ok("GET", resumenUrl, null);
        assertThat(new BigDecimal(JsonPath.read(pendiente, "$.reembolsosPendientes").toString())).isEqualByComparingTo("1416.00");
        String reembolso = """ 
                {"metodoPago":"EFECTIVO","referencia":"REEMBOLSO-PRUEBA"}
                """;
        ok("POST", API + "/cobranza/devoluciones/" + devolucionId + "/registrar", reembolso);
        enviar("POST", API + "/cobranza/devoluciones/" + devolucionId + "/registrar", reembolso, "ADMIN")
                .andExpect(status().isConflict());
        String finalizado = ok("GET", resumenUrl, null);
        assertThat(new BigDecimal(JsonPath.read(finalizado, "$.reembolsosPendientes").toString())).isZero();
        assertThat(new BigDecimal(JsonPath.read(finalizado, "$.reembolsosRealizados").toString())).isEqualByComparingTo("1416.00");
        assertThat(new BigDecimal(JsonPath.read(finalizado, "$.dineroNetoJD").toString())).isEqualByComparingTo("1416.00");
        assertThat(new BigDecimal(JsonPath.read(finalizado, "$.saldoVenta").toString())).isZero();
        org.mockito.Mockito.verifyNoInteractions(correo);
        org.mockito.Mockito.verify(sunat, org.mockito.Mockito.never()).emitir(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(sunat, org.mockito.Mockito.never()).emitirNotaCredito(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void asistenteConDevolucionesNoObtieneOtrosPrivilegiosDelAdministrador() throws Exception {
        var lucy = jwt().jwt(j -> j.subject(USUARIO).claim("preferred_username", USUARIO)
                .claim("realm_access", Map.of("roles", List.of("ASISTENTE", "PERM_DEVOLUCIONES"))))
                .authorities(j -> conversorDeRoles.convert(j).getAuthorities());
        mvc.perform(get(API + "/permisos").with(lucy)).andExpect(status().isForbidden());
        mvc.perform(get(API + "/auditoria").with(lucy)).andExpect(status().isForbidden());
        mvc.perform(get(API + "/reportes/rentabilidad").with(lucy)).andExpect(status().isForbidden());
        for (String ruta : List.of("/empresa/configuracion", "/configuracion/detracciones", "/descuentos/topes")) {
            mvc.perform(put(API + ruta).with(lucy).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post(API + "/inventario/ajustes").with(lucy)
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(patch(API + "/ventas/999999/anular").with(lucy)
                .contentType(MediaType.APPLICATION_JSON).content("{\"motivo\":\"Prueba de permiso\"}"))
                .andExpect(status().isForbidden());
        // Un administrador sí supera la autorización y alcanza la validación
        // del formulario. No se modifica la configuración por datos inválidos.
        mvc.perform(put(API + "/descuentos/topes").with(como("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void catalogoExigeRolYNoFiltraCostosAlAsistenteSinPermiso() throws Exception {
        Long id=crearProducto("Producto seguridad costos", "MATERIAL",10);
        mvc.perform(get(API+"/productos").with(como("offline_access"))).andExpect(status().isForbidden());
        mvc.perform(get(API+"/categorias").with(como("offline_access"))).andExpect(status().isForbidden());
        mvc.perform(get(API+"/areas-producto").with(como("offline_access"))).andExpect(status().isForbidden());
        var detalle=mvc.perform(get(API+"/productos/"+id).with(como("ASISTENTE")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(detalle).doesNotContain("costoBase","margenPorcentaje","ultimoCostoCompra").contains("precioVenta");
        var listado=mvc.perform(get(API+"/productos").with(como("ASISTENTE")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(listado).doesNotContain("costoBase","margenPorcentaje","ultimoCostoCompra");
        var autorizado=mvc.perform(get(API+"/productos/"+id).with(jwt().authorities(
                new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ASISTENTE"),
                new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_PERM_VER_RENTABILIDAD"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(autorizado).contains("costoBase","margenPorcentaje");
    }
}
