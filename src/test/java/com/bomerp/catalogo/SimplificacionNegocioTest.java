package com.bomerp.catalogo;

import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.catalogo.producto.dto.ProductoRequestDTO;
import com.bomerp.catalogo.producto.service.ProductoService;
import com.bomerp.catalogo.productocatalogo.controller.CatalogoPublicoController;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.clientes.cliente.repository.ClienteRepository;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.venta.service.VentaService;
import com.bomerp.config.datos.FiltroDatos;
import com.bomerp.seguridad.permisos.KeycloakAdminClient;
import com.bomerp.facturacion.ose.integration.OseClient;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:simplificacion;MODE=Oracle;DB_CLOSE_DELAY=-1", "spring.datasource.username=sa", "spring.datasource.password=",
 "spring.jpa.hibernate.ddl-auto=create-drop", "spring.jpa.properties.hibernate.default_schema=", "spring.sql.init.mode=never",
 "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:1/keys", "spring.mail.username=", "app.facturacion.modo=simulado", "app.catalogo-publico.habilitado=false"})
@Transactional
class SimplificacionNegocioTest {
 @Autowired ProductoService productos;
 @Autowired ClienteRepository clientes;
 @Autowired VentaService ventas;
 @Autowired com.bomerp.ventas.reporte.service.VentaReporteService reportes;
 @Autowired CatalogoPublicoController publico;
 @Autowired jakarta.persistence.EntityManager em;
 @MockitoBean KeycloakAdminClient keycloak;
 @MockitoBean OseClient ose;
 ProductoRequestDTO pedido(String nombre, boolean stock, Long categoria, Long area) {
  return new ProductoRequestDTO(nombre, "", categoria, Producto.Sector.CLIMATIZACION, new BigDecimal("100"), BigDecimal.ZERO,
   Producto.Moneda.SOLES, 3, 1, true, null, Producto.TipoProducto.EQUIPO, area, true, null, stock);
 }
 Producto equipo(String nombre, boolean stock) {
  var c=new com.bomerp.catalogo.categoria.entity.Categoria();c.setNombre("Aires split");em.persist(c);
  var a=new com.bomerp.catalogo.area.AreaProducto();a.setNombre("Climatización");em.persist(a);em.flush();
  return productos.crear(pedido(nombre, stock, c.getId(), a.getId()));
 }
 Cliente cliente(String nombre) {
  var c=new Cliente();c.setTipo(Cliente.TipoCliente.PERSONA_NATURAL);c.setDni(String.format("%08d", 70000001+clientes.count()));c.setNombreORazonSocial(nombre);return clientes.saveAndFlush(c);
 }
 Long vender(Cliente cliente, Producto equipo, int cantidad) {
  Long id=ventas.registrarVentaDirecta(cliente.getId(), List.of(new VentaService.ItemVentaDTO(equipo.getId(),cantidad,BigDecimal.ZERO)),
   Venta.TipoPago.CONTADO,null,Venta.Moneda.SOLES,new BigDecimal("3.5"),"prueba","prueba",null).id();
  em.flush(); return id;
 }
 @Test void equipoDeAlmacenDescuentaDevuelveYNoPermiteVenderMasDeLoDisponible() {
  var p=equipo("Aire almacenado",true);var c=cliente("Cliente sin marca");
  var id=vender(c,p,2);assertThat(p.getStockActual()).isEqualTo(1);
  assertThatThrownBy(()->vender(c,p,2)).hasMessageContaining("Stock insuficiente");
 }
 @Test void anularSinComprobanteDevuelveEquipoYElPedidoNoConsumeExistencias() {
  var c=cliente("Cliente sin marca");var almacen=equipo("Aire almacenado",true);
  var id=vender(c,almacen,2);ventas.anular(id,"Cliente canceló la compra", "prueba");assertThat(almacen.getStockActual()).isEqualTo(3);
  var pedido=equipo("Aire por pedido",false);var antes=pedido.getStockActual();vender(c,pedido,20);assertThat(pedido.getStockActual()).isEqualTo(antes);
  assertThat(productos.listarEnAlerta()).doesNotContain(pedido);
 }
 @Test void noCambiaElModoDeUnEquipoExistenteNiPublicaEjemplos() {
  var p=equipo("Aire almacenado",true);
  assertThat(publico.estado().get("habilitado")).isFalse();assertThat(publico.verCatalogo()).isEmpty();
  equipo("[Prueba] Aire de demostración",false);
  assertThat(new CatalogoPublicoController(productos,true).verCatalogo()).extracting(x->x.nombre()).containsExactly("Aire almacenado");
  assertThatThrownBy(()->productos.actualizar(p.getId(),pedido(p.getNombre(),false,p.getCategoria().getId(),p.getArea().getId())))
   .hasMessageContaining("conserve el historial");
 }
 @Test void separaEjemplosAntesDePaginarYExportaLosMismosTotales() throws Exception {
  var p=equipo("Aire por pedido",false);var real=cliente("Cliente sin marca");
  var prueba=cliente("[Prueba] Cliente ficticio");
  vender(real,p,1);vender(prueba,p,2);
  var r=ventas.reportePagina(null,null,null,null,0,1,null,FiltroDatos.SIN_MARCA);
  assertThat(r.ventas().contenido()).extracting(v->v.clienteNombre()).containsExactly("Cliente sin marca");
  assertThat(r.resumen()).hasSize(1);assertThat(r.resumen().getFirst().cantidad()).isEqualTo(1);
  assertThat(r.resumen().getFirst().montoTotal()).isEqualByComparingTo("118");
  assertThat(ventas.reportePagina(null,null,null,null,0,1,null,FiltroDatos.PRUEBA).resumen().getFirst().montoTotal()).isEqualByComparingTo("236");
  try(var w=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(reportes.exportarExcel(null,null,null,null,FiltroDatos.SIN_MARCA)))) {
   var texto=new StringBuilder();for(var hoja:w)for(var fila:hoja)for(var celda:fila)texto.append(celda).append(" ");
   assertThat(texto.toString()).contains("Cliente sin marca").doesNotContain("Cliente ficticio");
  }
 }
 @Test void marcasNoConfundenNombresParecidos() {
  assertThat(FiltroDatos.esPrueba(" [PRUEBA] Cliente")).isTrue();
  assertThat(FiltroDatos.esPrueba("Empresa Ejemplo Norte S.A.C.")).isTrue();
  assertThat(FiltroDatos.esPrueba("Empresa Ejemplos S.A.C.")).isFalse();
  assertThat(FiltroDatos.esPrueba("Pruebas de funcionamiento SAC")).isFalse();
 }
}
