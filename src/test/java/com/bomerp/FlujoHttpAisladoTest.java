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
    @Autowired private com.bomerp.ventas.venta.service.VentaService ventaService;
    @Autowired private com.bomerp.reportes.mensual.CierreMensualService cierreMensual;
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
    void contadoConDetraccionPermanecePendienteHastaConstanciaYReabreAlAnularla() throws Exception {
        var empresa=ok("POST",API+"/clientes","""
            {"tipo":"EMPRESA","ruc":"20100070970","nombreORazonSocial":"[Prueba] Contado con detracción"}
            """);
        long cliente=((Number)JsonPath.read(empresa,"$.id")).longValue();
        Long servicio=crearProducto("Instalación prueba contado","SERVICIO",null);
        String alta=ok("POST",API+"/ventas/directa","""
            {"clienteId":%d,"tipoPago":"CONTADO","moneda":"SOLES","tipoCambio":3.5,
             "clasificacionDetraccion":"CONSTRUCCION","trabajoContratado":"INSTALACION",
             "items":[{"productoId":%d,"cantidad":1}]}
            """.formatted(cliente,servicio));
        long id=((Number)JsonPath.read(alta,"$.id")).longValue();
        assertThat((String)JsonPath.read(alta,"$.estadoPago")).isEqualTo("PENDIENTE");
        assertThat(new BigDecimal(JsonPath.read(alta,"$.montoDeduccion").toString())).isEqualByComparingTo("57");
        // Simular la marca antigua de contado pagado: la lectura también corrige ventas previas.
        ventaService.obtenerPorIdPublico(id).setEstadoPago(com.bomerp.ventas.venta.entity.Venta.EstadoPago.PAGADO);
        String ruta=API+"/cobranza/ventas/"+id+"/resumen-economico";
        String inicial=ok("GET",ruta,null);
        for(String campo:List.of("deduccionesPendientes","saldoVenta"))
            assertThat(new BigDecimal(JsonPath.read(inicial,"$."+campo).toString())).isEqualByComparingTo("57");
        assertThat(new BigDecimal(JsonPath.read(inicial,"$.dineroRecibidoJD").toString())).isEqualByComparingTo("1359");
        assertThat(new BigDecimal(JsonPath.read(inicial,"$.saldoPorCobrarJD").toString())).isZero();
        var mensual=cierreMensual.obtener(LocalDate.now().getYear(),LocalDate.now().getMonthValue()).cobranza().ventas()
                .stream().filter(f->f.ventaId()==id).findFirst().orElseThrow().importes();
        assertThat(mensual.deduccionesPendientes()).isEqualByComparingTo("57");
        assertThat(mensual.dineroRecibidoJD()).isEqualByComparingTo("1359");
        assertThat((String)JsonPath.read(ok("GET",API+"/ventas/"+id,null),"$.estadoPago")).isEqualTo("PENDIENTE");
        assertThat(ok("GET",API+"/cobranza/por-cobrar?clienteId="+cliente,null)).contains("\"ventaId\":"+id);
        String cuerpo="""
            {"clienteId":%d,"moneda":"SOLES","metodoPago":"DETRACCION","referencia":"%s",
             "abonos":[{"ventaId":%d,"monto":%s}]}
            """;
        String parcial=ok("POST",API+"/cobranza/cobros",cuerpo.formatted(cliente,"CONSTANCIA-PARCIAL",id,"20"));
        long cobroId=((Number)JsonPath.read(parcial,"$.id")).longValue();
        assertThat(new BigDecimal(JsonPath.read(ok("GET",ruta,null),"$.saldoVenta").toString())).isEqualByComparingTo("37");
        enviar("POST",API+"/cobranza/cobros",cuerpo.formatted(cliente,"CONSTANCIA-EXCESO",id,"38"),"ADMIN")
                .andExpect(status().isConflict());
        ok("POST",API+"/cobranza/cobros",cuerpo.formatted(cliente,"CONSTANCIA-FINAL",id,"37"));
        assertThat(new BigDecimal(JsonPath.read(ok("GET",ruta,null),"$.saldoVenta").toString())).isZero();
        assertThat((String)JsonPath.read(ok("GET",API+"/ventas/"+id,null),"$.estadoPago")).isEqualTo("PAGADO");
        ok("POST",API+"/cobranza/cobros/"+cobroId+"/anular","{\"motivo\":\"Constancia registrada equivocadamente\"}");
        String reabierta=ok("GET",ruta,null);
        assertThat(new BigDecimal(JsonPath.read(reabierta,"$.saldoVenta").toString())).isEqualByComparingTo("20");
        assertThat(new BigDecimal(JsonPath.read(reabierta,"$.dineroRecibidoJD").toString())).isEqualByComparingTo("1359");
    }

    @Test
    void conversionAlContadoEnDolaresMantienePendienteLaConstanciaSinDuplicarElNeto() throws Exception {
        long cliente=((Number)JsonPath.read(ok("POST",API+"/clientes","""
            {"tipo":"EMPRESA","ruc":"20100070970","nombreORazonSocial":"[Prueba] Contado dólares"}
            """),"$.id")).longValue();
        Long servicio=crearProducto("Instalación prueba dólares","SERVICIO",null);
        long p=((Number)JsonPath.read(ok("POST",API+"/proformas","""
            {"clienteId":%d,"moneda":"DOLARES","tipoCambio":3.50,"diasVigencia":15,
             "items":[{"productoId":%d,"cantidad":1}]}
            """.formatted(cliente,servicio)),"$.id")).longValue();
        ok("POST",API+"/proformas/"+p+"/aceptar",null);
        var alta=ok("POST",API+"/ventas/desde-proforma/"+p+"?tipoPago=CONTADO","""
            {"clasificacionDetraccion":"CONSTRUCCION","trabajoContratado":"INSTALACION"}
            """);
        long id=((Number)JsonPath.read(alta,"$.id")).longValue();
        assertThat((String)JsonPath.read(alta,"$.estadoPago")).isEqualTo("PENDIENTE");
        var monto=new BigDecimal(JsonPath.read(alta,"$.montoDeduccion").toString());
        assertThat(monto).isEqualByComparingTo("16.29");
        var ruta=API+"/cobranza/ventas/"+id+"/resumen-economico";
        assertThat(new BigDecimal(JsonPath.read(ok("GET",ruta,null),"$.dineroRecibidoJD").toString())).isEqualByComparingTo("388.28");
        // Una marca histórica PAGADO tampoco debe impedir registrar la constancia completa.
        ventaService.obtenerPorIdPublico(id).setEstadoPago(com.bomerp.ventas.venta.entity.Venta.EstadoPago.PAGADO);
        ok("POST",API+"/cobranza/cobros","""
            {"clienteId":%d,"moneda":"DOLARES","metodoPago":"DETRACCION","referencia":"CONSTANCIA-USD",
             "abonos":[{"ventaId":%d,"monto":16.29}]}
            """.formatted(cliente,id));
        var finalizado=ok("GET",ruta,null);
        assertThat(new BigDecimal(JsonPath.read(finalizado,"$.saldoVenta").toString())).isZero();
        assertThat(new BigDecimal(JsonPath.read(finalizado,"$.dineroRecibidoJD").toString())).isEqualByComparingTo("388.28");
    }

    @Test
    void recordatorioSeRevisaAntesDelEnvioYNoDuplicaElCorreo() throws Exception {
        long producto=crearProducto("Equipo recordatorio","EQUIPO",null);
        long venta=((Number)JsonPath.read(ok("POST",API+"/ventas/directa","""
          {"clienteId":%d,"tipoPago":"CREDITO","moneda":"SOLES","trabajoContratado":"SOLO_BIENES",
           "clasificacionDetraccion":"NO_SUJETO","items":[{"productoId":%d,"cantidad":1}]}
          """.formatted(clienteId,producto)),"$.id")).longValue();
        String ruta=API+"/cobranza/ventas/"+venta+"/recordatorio";
        String borrador=ok("GET",ruta,null);
        org.mockito.Mockito.verifyNoInteractions(correo);
        String revision=JsonPath.read(borrador,"$.revision");
        var datos=new java.util.HashMap<String,Object>();
        datos.put("id",java.util.UUID.randomUUID().toString());datos.put("canal","CORREO");
        datos.put("destinatario","cliente@example.com");datos.put("asunto","Recordatorio revisado");
        datos.put("mensaje","Mensaje editado por Lucy: <script>alert(1)</script>");datos.put("revision",revision);datos.put("confirmado",false);
        enviar("POST",ruta,mapper.writeValueAsString(datos),"ASISTENTE").andExpect(status().isBadRequest());
        org.mockito.Mockito.verifyNoInteractions(correo);
        datos.put("confirmado",true);
        org.mockito.Mockito.when(correo.enviarConAdjuntos(org.mockito.ArgumentMatchers.any())).thenReturn("<prueba@local>");
        String json=mapper.writeValueAsString(datos);
        enviar("POST",ruta,json,"ASISTENTE").andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.estado").value("ACEPTADO_SMTP"));
        ok("POST",ruta,json); // La misma solicitud tampoco se reenvía al repetir la confirmación.
        var captor=org.mockito.ArgumentCaptor.forClass(com.bomerp.notificaciones.notificacion.service.NotificadorCorreo.MensajeCorreo.class);
        org.mockito.Mockito.verify(correo,org.mockito.Mockito.times(1)).enviarConAdjuntos(captor.capture());
        assertThat(captor.getValue().html()).contains("&lt;script&gt;").doesNotContain("<script>");
        assertThat(captor.getValue().html()).contains("cid:logo","Saldo pendiente de pago a JD","Mensaje editado por Lucy:");
        assertThat(captor.getValue().asunto()).isEqualTo("Recordatorio revisado");
        datos.put("mensaje","Cambió el mensaje después del intento");
        enviar("POST",ruta,mapper.writeValueAsString(datos),"ADMIN").andExpect(status().isConflict());
        String idCorreo=datos.get("id").toString();
        datos.put("id",java.util.UUID.randomUUID().toString());datos.put("canal","WHATSAPP");datos.put("destinatario","999111222");
        String whatsapp=ok("POST",ruta,mapper.writeValueAsString(datos));
        assertThat((String)JsonPath.read(whatsapp,"$.estado")).isEqualTo("PREPARADO_WHATSAPP");
        assertThat((String)JsonPath.read(whatsapp,"$.enlace")).startsWith("https://wa.me/51999111222?text=");
        org.mockito.Mockito.verify(correo,org.mockito.Mockito.times(1)).enviarConAdjuntos(org.mockito.ArgumentMatchers.any());
        String confirmacion=ruta+"/"+datos.get("id")+"/confirmar-whatsapp";
        enviar("POST",confirmacion,"{\"confirmado\":true}",null).andExpect(status().isUnauthorized());
        enviar("POST",confirmacion,"{\"confirmado\":true}","offline_access").andExpect(status().isForbidden());
        enviar("POST",confirmacion,"{\"confirmado\":false}","ASISTENTE").andExpect(status().isBadRequest());
        String confirmado=ok("POST",confirmacion,"{\"confirmado\":true}");
        assertThat((String)JsonPath.read(confirmado,"$.estado")).isEqualTo("WHATSAPP_CONFIRMADO");
        assertThat((String)JsonPath.read(confirmado,"$.confirmadoPor")).isEqualTo(USUARIO);
        assertThat((Object)JsonPath.read(confirmado,"$.enlace")).isNull();
        assertThat((String)JsonPath.read(ok("POST",confirmacion,"{\"confirmado\":true}"),"$.confirmadoEn"))
                .isEqualTo((String)JsonPath.read(confirmado,"$.confirmadoEn"));
        enviar("POST",ruta+"/"+idCorreo+"/confirmar-whatsapp","{\"confirmado\":true}","ADMIN").andExpect(status().isConflict());
        String resumen=ok("GET",API+"/cobranza/recordatorios?ventaIds="+venta,null);
        assertThat((List<?>)JsonPath.read(resumen,"$")).hasSize(2);
        assertThat(resumen).contains("ACEPTADO_SMTP","WHATSAPP_CONFIRMADO",USUARIO);
        enviar("GET",API+"/cobranza/recordatorios?ventaIds="+venta,null,null).andExpect(status().isUnauthorized());
        org.mockito.Mockito.verify(correo,org.mockito.Mockito.times(1)).enviarConAdjuntos(org.mockito.ArgumentMatchers.any());
        ok("POST",API+"/cobranza/cobros","""
          {"clienteId":%d,"moneda":"SOLES","metodoPago":"TRANSFERENCIA","referencia":"PAGO-TRAS-REVISION",
           "abonos":[{"ventaId":%d,"monto":100}]}
          """.formatted(clienteId,venta));
        datos.put("id",java.util.UUID.randomUUID().toString());
        enviar("POST",ruta,mapper.writeValueAsString(datos),"ADMIN").andExpect(status().isConflict());
        assertThat(ok("GET",ruta+"/historial",null)).contains("ACEPTADO_SMTP","WHATSAPP_CONFIRMADO");
    }

    @Test
    void recordatorioNoReintentaFallosNiResultadosInciertosYExigeAcceso() throws Exception {
        long producto=crearProducto("Equipo recordatorio incierto","EQUIPO",null);
        long venta=((Number)JsonPath.read(ok("POST",API+"/ventas/directa","""
          {"clienteId":%d,"tipoPago":"CREDITO","moneda":"SOLES","trabajoContratado":"SOLO_BIENES",
           "clasificacionDetraccion":"NO_SUJETO","items":[{"productoId":%d,"cantidad":1}]}
          """.formatted(clienteId,producto)),"$.id")).longValue();
        String ruta=API+"/cobranza/ventas/"+venta+"/recordatorio";
        enviar("GET",ruta,null,null).andExpect(status().isUnauthorized());
        enviar("GET",ruta,null,"offline_access").andExpect(status().isForbidden());
        String revision=JsonPath.read(ok("GET",ruta,null),"$.revision");
        for(boolean incierto:List.of(false,true)) {
            String cuerpo=mapper.writeValueAsString(java.util.Map.of("id",java.util.UUID.randomUUID().toString(),
                "canal","CORREO","destinatario","cliente@example.com","asunto","Prueba controlada",
                "mensaje","Mensaje de prueba","revision",revision,"confirmado",true));
            var fallo=incierto?new com.bomerp.notificaciones.notificacion.service.NotificadorCorreo.CorreoNoEnviadoException("Sin confirmación",new RuntimeException("Timeout"))
                    :new com.bomerp.notificaciones.notificacion.service.NotificadorCorreo.CorreoNoEnviadoException("Sin configuración");
            org.mockito.Mockito.doThrow(fallo).when(correo).enviarConAdjuntos(org.mockito.ArgumentMatchers.any());
            assertThat((String)JsonPath.read(ok("POST",ruta,cuerpo),"$.estado")).isEqualTo(incierto?"INCIERTO":"FALLIDO");
            ok("POST",ruta,cuerpo);
        }
        org.mockito.Mockito.verify(correo,org.mockito.Mockito.times(2)).enviarConAdjuntos(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void asistenteConDevolucionesNoObtieneOtrosPrivilegiosDelAdministrador() throws Exception {
        var lucy = jwt().jwt(j -> j.subject(USUARIO).claim("preferred_username", USUARIO)
                .claim("realm_access", Map.of("roles", List.of("ASISTENTE", "PERM_DEVOLUCIONES"))))
                .authorities(j -> conversorDeRoles.convert(j).getAuthorities());
        mvc.perform(get(API + "/permisos").with(lucy)).andExpect(status().isForbidden());
        mvc.perform(get(API + "/auditoria").with(lucy)).andExpect(status().isForbidden());
        mvc.perform(get(API + "/accesos").with(lucy)).andExpect(status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                API + "/accesos/usuarios/u1/sesiones/s1").with(lucy)).andExpect(status().isForbidden());
        mvc.perform(get(API + "/accesos")).andExpect(status().isUnauthorized());
        mvc.perform(get(API + "/accesos").with(como("ADMIN"))).andExpect(status().isOk());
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
