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
class ProformaDatosPersistenciaTest {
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
}
