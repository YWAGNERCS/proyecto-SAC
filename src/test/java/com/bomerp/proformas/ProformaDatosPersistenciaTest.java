package com.bomerp.proformas;

import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.catalogo.producto.repository.ProductoRepository;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.clientes.cliente.repository.ClienteRepository;
import com.bomerp.proformas.proforma.entity.Proforma;
import com.bomerp.proformas.proforma.repository.ProformaRepository;
import com.bomerp.proformas.proforma.service.ProformaService;
import com.bomerp.proformas.proformarequest.entity.ProformaRequest;
import com.bomerp.proformas.proforma.dto.DatosCotizacionDTO;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:proforma-datos;MODE=Oracle;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa","spring.datasource.password=","spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.default_schema=","spring.sql.init.mode=never",
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:1/keys","spring.mail.username=",
        "app.facturacion.modo=simulado"})
@Transactional
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
class ProformaDatosPersistenciaTest {
    @Autowired com.bomerp.tributacion.TasasDetraccionService tasas;
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;
    @Autowired ProformaService servicio;
    @Autowired ProformaRepository proformas;
    @Autowired ClienteRepository clientes;
    @Autowired ProductoRepository productos;
    @Autowired EntityManager em;
    @Autowired com.bomerp.ventas.venta.service.VentaService ventas;
    @Autowired com.bomerp.ventas.venta.repository.VentaRepository ventasRepo;
    @MockitoBean com.bomerp.seguridad.permisos.KeycloakAdminClient keycloak;
    @MockitoBean com.bomerp.facturacion.ose.integration.OseClient ose;
    @MockitoBean com.bomerp.notificaciones.notificacion.service.NotificadorCorreo correo;
    @MockitoBean com.bomerp.notificaciones.notificacion.service.NotificadorWhatsApp whatsapp;

    @Test void guardaYRecuperaCondicionesFirmaYDosAmbientesDelMismoProducto() throws Exception {
        var cliente=new Cliente();cliente.setTipo(Cliente.TipoCliente.EMPRESA);cliente.setRuc("20000000001");cliente.setNombreORazonSocial("Cliente de prueba");clientes.save(cliente);
        var producto=new Producto();producto.setNombre("Servicio original");producto.setDescripcion("Descripción original");producto.setMoneda(Producto.Moneda.SOLES);
        producto.setSector(Producto.Sector.SERVICIO);producto.setCostoBase(new BigDecimal("100"));producto.setMargenPorcentaje(BigDecimal.ZERO);productos.save(producto);
        var imagen=new java.awt.image.BufferedImage(2,2,java.awt.image.BufferedImage.TYPE_INT_RGB);var out=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(imagen,"png",out);
        String firma="data:image/png;base64,"+java.util.Base64.getEncoder().encodeToString(out.toByteArray());
        var datos=new DatosCotizacionDTO("Compras","Oficinas","Alcance acordado","No incluye piezas","Inmediato","1 día","Condiciones acordadas","Responsable de prueba","Comercial",firma,false);
        var solicitud=new ProformaRequest.CrearProformaDTO(cliente.getId(),Proforma.Moneda.SOLES,5,
                java.util.List.of(new ProformaRequest.ItemDTO(producto.getId(),2,null,null,null,"Oficina 1","Unid.","Limpieza"),
                        new ProformaRequest.ItemDTO(producto.getId(),1,null,null,null,"Oficina 2","Unid.","Pruebas")),new BigDecimal("3.5"),"60 % / 40 %",datos);
        var creada=servicio.crear(solicitud);em.flush();em.clear();
        var guardada=proformas.findById(creada.id()).orElseThrow();
        assertThat(guardada.getCotizacion().getFirmaImagen()).isEqualTo(firma);
        assertThat(guardada.getCotizacion().getExclusiones()).isEqualTo("No incluye piezas");
        assertThat(guardada.getItems()).extracting(i->i.getAmbiente()).containsExactly("Oficina 1","Oficina 2");
        assertThat(guardada.calcularTotal()).isEqualByComparingTo("354.00");
        var cambiado=productos.findById(producto.getId()).orElseThrow();cambiado.setNombre("Renombrado");cambiado.setDescripcion("Otra descripción");em.flush();em.clear();
        var respuesta=servicio.listar(null,cliente.getId()).getFirst();
        assertThat(respuesta.items().getFirst().productoNombre()).isEqualTo("Servicio original");
        assertThat(respuesta.items().getFirst().descripcionAmpliada()).isEqualTo("Limpieza");
        assertThat(respuesta.cotizacion().firmaImagen()).isNull();assertThat(respuesta.cotizacion().tieneFirma()).isTrue();
        proformas.findById(creada.id()).orElseThrow().setEstado(Proforma.EstadoProforma.ACEPTADA);em.flush();
        var venta=ventas.convertirProformaEnVenta(creada.id(),com.bomerp.ventas.venta.entity.Venta.TipoPago.CONTADO,null);
        var registrada=ventasRepo.findById(venta.id()).orElseThrow();
        assertThat(registrada.getDetalles()).extracting(d->d.getDescripcion()).containsOnly("Servicio original");
        assertThat(registrada.calcularTotal()).isEqualByComparingTo("354.00");
    }

    @Test void conservaDetraccionDeLaCotizacionAlConvertirSinDependerDelCatalogo() {
        var clase=com.bomerp.catalogo.producto.entity.ClasificacionDetraccion.CONSTRUCCION;
        var cliente=new Cliente();cliente.setTipo(Cliente.TipoCliente.EMPRESA);cliente.setRuc("20000000002");cliente.setNombreORazonSocial("Cliente obra");clientes.save(cliente);
        var producto=new Producto();producto.setNombre("Instalacion");producto.setMoneda(Producto.Moneda.SOLES);
        producto.setSector(Producto.Sector.SERVICIO);producto.setCostoBase(new BigDecimal("2500"));producto.setMargenPorcentaje(BigDecimal.ZERO);productos.save(producto);
        var datos=new DatosCotizacionDTO(null,null,null,null,null,null,null,null,null,null,false,clase);
        var solicitud=new ProformaRequest.CrearProformaDTO(cliente.getId(),Proforma.Moneda.SOLES,15,
                java.util.List.of(new ProformaRequest.ItemDTO(producto.getId(),1,null)),new BigDecimal("3.5"),null,datos);
        var creada=servicio.crear(solicitud);em.flush();em.clear();
        assertThat(servicio.listar(null,cliente.getId()).getFirst().cotizacion().clasificacionDetraccion()).isEqualTo(clase);
        assertThat(servicio.listar(null,cliente.getId()).getFirst().cotizacion().porcentajeDetraccion()).isEqualByComparingTo("4");
        var nuevas=tasas.listar().stream().map(t->new com.bomerp.tributacion.TasasDetraccionService.Cambio(t.clasificacion(),
                t.clasificacion()==clase?new BigDecimal("6"):t.porcentaje(),t.version())).toList();
        tasas.guardar(nuevas,"admin-prueba");
        assertThat(tasas.porcentaje(clase)).isEqualByComparingTo("6");
        var resumen=ventas.creditoDeProforma(creada.id());
        assertThat(resumen.porcentaje()).isEqualByComparingTo("4");
        assertThat(resumen.deduccion()).isEqualByComparingTo("118.00");
        var guardada=proformas.findById(creada.id()).orElseThrow();guardada.setEstado(Proforma.EstadoProforma.ACEPTADA);em.flush();
        var venta=ventas.convertirProformaEnVenta(creada.id(),com.bomerp.ventas.venta.entity.Venta.TipoPago.CONTADO,null);
        em.flush();em.clear();
        var registrada=ventasRepo.findById(venta.id()).orElseThrow();
        assertThat(registrada.getPorcentajeDeduccion()).isEqualByComparingTo("4");
        assertThat(registrada.getMontoDeduccion()).isEqualByComparingTo("118.00");
        assertThat(productos.findById(producto.getId()).orElseThrow().getClasificacionDetraccion()).isNull();
        var directa=ventas.registrarVentaDirecta(cliente.getId(),java.util.List.of(new com.bomerp.ventas.venta.service.VentaService.ItemVentaDTO(producto.getId(),1,BigDecimal.ZERO)),
                com.bomerp.ventas.venta.entity.Venta.TipoPago.CONTADO,null,com.bomerp.ventas.venta.entity.Venta.Moneda.SOLES,new BigDecimal("3.5"),
                "admin","admin",null,null,null,clase);
        var nuevaVenta=ventasRepo.findById(directa.id()).orElseThrow();
        assertThat(nuevaVenta.getPorcentajeDeduccion()).isEqualByComparingTo("6");
        assertThat(nuevaVenta.getMontoDeduccion()).isEqualByComparingTo("177.00");
    }

    @Test void soloAdminPuedeEditarTasasYAsistentePuedeConsultar() throws Exception {
        var jwt=org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/admin/configuracion/detracciones")
                .with(jwt.authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ASISTENTE")))
                .contentType("application/json").content("[]"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/admin/configuracion/detracciones")
                .with(jwt.authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ASISTENTE"))))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.length()").value(11));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/admin/configuracion/detracciones/catalogo")
                .with(jwt.authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ASISTENTE"))))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.length()").value(36))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$[?(@.codigo=='027')].habilitado").value(org.hamcrest.Matchers.contains(false)));
    }
    @Test void elAmbienteConfirmadoDebeCoincidirAntesDeEmitir() {
        ventas.validarAmbienteConfirmado("SIMULADO");
        assertThatThrownBy(()->ventas.validarAmbienteConfirmado("PRODUCCION")).hasMessageContaining("ambiente de emisión cambió");
    }
    @Test void noSePuedeSaltarLaDeclaracionDeTrabajoPorLaApi() throws Exception {
        var jwt=org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt()
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"));
        String incompatible="""
          {"clienteId":1,"tipoPago":"CONTADO","moneda":"SOLES","items":[{"productoId":1,"cantidad":1}],
           "clasificacionDetraccion":"CONSTRUCCION","trabajoContratado":"MANTENIMIENTO"}
          """;
        for(String ruta:java.util.List.of("/api/v1/admin/ventas/directa/resumen","/api/v1/admin/ventas/directa","/api/v1/admin/ventas/desde-proforma/999?tipoPago=CONTADO")) {
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(ruta).with(jwt)
                    .contentType("application/json").content(incompatible))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isConflict())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.message").value(org.hamcrest.Matchers.containsString("no coincide")));
        }
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/admin/ventas/desde-proforma/999/credito")
                .param("trabajoContratado","INSTALACION").with(jwt))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isConflict())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Falta confirmar")));
    }
}
