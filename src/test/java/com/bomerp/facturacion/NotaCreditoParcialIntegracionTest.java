package com.bomerp.facturacion;

import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.clientes.cliente.repository.ClienteRepository;
import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.catalogo.producto.repository.ProductoRepository;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.venta.service.VentaService;
import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.facturacion.comprobante.repository.ComprobanteRepository;
import com.bomerp.facturacion.notacredito.repository.NotaCreditoRepository;
import com.bomerp.facturacion.notacredito.dto.NotaCreditoParcialRequest;
import com.bomerp.facturacion.facturacion.service.FacturacionService;
import com.bomerp.facturacion.pdf.service.NotaCreditoPdfService;
import com.bomerp.facturacion.ose.integration.OseClient;
import com.bomerp.cobranza.devolucion.service.DevolucionService;
import com.bomerp.cobranza.cobro.service.CobranzaService;
import com.bomerp.seguridad.permisos.KeycloakAdminClient;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:nota-parcial;MODE=Oracle;DB_CLOSE_DELAY=-1","spring.datasource.username=sa","spring.datasource.password=",
 "spring.jpa.hibernate.ddl-auto=create-drop","spring.jpa.properties.hibernate.default_schema=","spring.sql.init.mode=never",
 "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:1/keys","spring.mail.username=","app.facturacion.modo=simulado"})
@Transactional
class NotaCreditoParcialIntegracionTest {
 @Autowired ClienteRepository clientes; @Autowired ProductoRepository productos; @Autowired VentaService ventas;
 @Autowired ComprobanteRepository comprobantes; @Autowired NotaCreditoRepository notas; @Autowired FacturacionService facturacion;
 @Autowired com.bomerp.inventario.kardex.service.KardexService kardex;
 @Autowired NotaCreditoPdfService pdf; @Autowired DevolucionService devoluciones; @Autowired CobranzaService cobranza;
 @Autowired com.bomerp.postventa.mantenimiento.repository.MantenimientoRepository mantenimientos;
 @Autowired com.bomerp.servicios.orden.repository.OrdenTrabajoRepository ordenes;
 @Autowired com.bomerp.ventas.reporte.service.VentaReporteService reportes;
 @Autowired com.bomerp.reportes.mensual.CierreMensualService cierreMensual;
 @MockitoBean OseClient ose; @MockitoBean KeycloakAdminClient keycloak;
 Comprobante factura(Venta.TipoPago pago) {
  var c=new Cliente(); c.setTipo(Cliente.TipoCliente.EMPRESA); c.setNombreORazonSocial("Cliente devolución prueba");c.setRuc("20100066603");clientes.save(c);
  var p=new Producto();p.setNombre("Material devolución prueba");p.setSector(Producto.Sector.MATERIAL_SERVICIO);p.setStockActual(10);p.setStockMinimo(0);
  p.setCostoBase(new BigDecimal("100"));p.setMargenPorcentaje(BigDecimal.ZERO);p.setMoneda(Producto.Moneda.SOLES);productos.save(p);
  var v=ventas.registrarVentaDirecta(c.getId(),List.of(new VentaService.ItemVentaDTO(p.getId(),4,new BigDecimal("10"))),pago,30,Venta.Moneda.SOLES,null,"prueba","prueba",null);
  var original=facturacion.emitirComprobanteParaVenta(v.id());original.setEstadoSunat(Comprobante.EstadoSunat.ACEPTADO);
  return original;
 }
 NotaCreditoParcialRequest request(Long linea,int cantidad,boolean stock) {
  return new NotaCreditoParcialRequest(UUID.randomUUID(),"Devolución de unidades de prueba",List.of(new NotaCreditoParcialRequest.Linea(linea,cantidad,stock)));
 }
 @Autowired com.bomerp.postventa.mantenimiento.service.MantenimientoService servicioMantenimientos;
 @Autowired jakarta.persistence.EntityManager entityManager;
 @Test void kardexConsultaNotasConBinariosSinDuplicarSusLineas() {
  var c=factura(Venta.TipoPago.CREDITO);var d=c.getVenta().getDetalles().getFirst();
  facturacion.emitirNotaParcial(c.getId(),request(d.getId(),1,true),"prueba");
  var nota=notas.findAllByComprobanteReferencia_IdOrderByIdAsc(c.getId()).getFirst();
  var copia=new com.bomerp.facturacion.notacredito.entity.LineaNotaCredito();
  var linea=nota.getLineas().getFirst();
  copia.setDetalleVentaId(linea.getDetalleVentaId());copia.setDescripcion(linea.getDescripcion());
  copia.setUnidadMedida(linea.getUnidadMedida());copia.setCantidad(1);
  copia.setBase(linea.getBase());copia.setReingresarStock(true);nota.getLineas().add(copia);
  nota.getEnvio().setXmlFirmado(new byte[]{1,2,3});nota.getEnvio().setCdr(new byte[]{4,5,6});
  var productoId=d.getProducto().getId();var notaId=nota.getId();
  entityManager.flush();entityManager.clear();
  assertThat(notas.conReingresoDeProducto(productoId)).extracting(n->n.getId()).containsExactly(notaId);
  assertThat(notas.conReingresoDeProducto(-1L)).isEmpty();
  assertThat(kardex.kardex(productoId,null,null).totalDevoluciones()).isEqualTo(2);
 }
 @Test void detalleDeVentaIncluyeVisitasLejanasCanceladasYDeSusEquiposSinMezclarOtrasVentas() {
  var venta=factura(Venta.TipoPago.CREDITO).getVenta();
  var otraVenta=factura(Venta.TipoPago.CREDITO).getVenta();
  var futura=visita(venta,com.bomerp.postventa.mantenimiento.entity.Mantenimiento.EstadoMantenimiento.PENDIENTE);
  futura.setFechaProgramada(java.time.LocalDate.now().plusYears(5)); futura.setTecnico("Técnico de detalle"); futura.setOrdenTrabajoId(999L);
  var cancelada=visita(venta,com.bomerp.postventa.mantenimiento.entity.Mantenimiento.EstadoMantenimiento.CANCELADO);
  cancelada.setFechaProgramada(java.time.LocalDate.now().minusDays(2));
  var realizada=visita(venta,com.bomerp.postventa.mantenimiento.entity.Mantenimiento.EstadoMantenimiento.REALIZADO);
  realizada.setFechaRealizada(java.time.LocalDate.now().minusDays(1));
  var ajena=visita(otraVenta,com.bomerp.postventa.mantenimiento.entity.Mantenimiento.EstadoMantenimiento.PENDIENTE);
  var equipo=new com.bomerp.postventa.equipo.entity.EquipoInstalado();
  equipo.setCliente(venta.getCliente()); equipo.setVenta(venta); equipo.setProducto(venta.getDetalles().get(0).getProducto());
  equipo.setFechaInstalacion(java.time.LocalDate.now()); equipo.setNumeroSerie("PRUEBA-DETALLE"); entityManager.persist(equipo);
  var propiaEquipo=visita(venta,com.bomerp.postventa.mantenimiento.entity.Mantenimiento.EstadoMantenimiento.PENDIENTE);
  propiaEquipo.setVenta(null); propiaEquipo.setEquipo(equipo); entityManager.flush();
  var visitas=servicioMantenimientos.deVenta(venta.getId());
  assertThat(visitas).extracting(com.bomerp.postventa.mantenimiento.dto.MantenimientoResponseDTO::id)
    .containsExactlyInAnyOrder(futura.getId(),cancelada.getId(),realizada.getId(),propiaEquipo.getId()).doesNotContain(ajena.getId());
  assertThat(visitas.get(0).estado()).isEqualTo("CANCELADO");
  var ultima=visitas.get(visitas.size()-1);
  assertThat(ultima.fechaProgramada()).isEqualTo(futura.getFechaProgramada());
  assertThat(ultima.tecnico()).isEqualTo("Técnico de detalle"); assertThat(ultima.ordenTrabajoId()).isEqualTo(999L);
  assertThat(servicioMantenimientos.deVenta(Long.MAX_VALUE)).isEmpty();
 }
 @Test void detalleIndividualConservaImportesVigentesYRechazaVentaInexistente() {
  var original=factura(Venta.TipoPago.CREDITO); var venta=original.getVenta();
  facturacion.emitirNotaParcial(original.getId(),request(venta.getDetalles().get(0).getId(),1,false),"lucy");
  var detalle=ventas.detalle(venta.getId());
  assertThat(detalle.id()).isEqualTo(venta.getId());
  assertThat(detalle.total()).isEqualByComparingTo("424.80");
  assertThat(detalle.importeVigente()).isEqualByComparingTo("318.60");
  assertThat(detalle.detalles()).hasSize(1);
  assertThatThrownBy(()->ventas.detalle(Long.MAX_VALUE))
    .isInstanceOf(com.bomerp.config.RecursoNoEncontradoException.class);
 }
 @Autowired com.bomerp.cobranza.resumen.ResumenEconomicoService resumenEconomico;
 @Autowired com.bomerp.cobranza.cobro.repository.CobroRepository cobros;
 @Test void resumenDistingueLaNotaDelReembolsoRealDelDinero() {
  var c=factura(Venta.TipoPago.CONTADO);var v=c.getVenta();
  facturacion.emitirNotaParcial(c.getId(),request(v.getDetalles().getFirst().getId(),1,false),"lucy");
  var antes=resumenEconomico.deVenta(v.getId());
  assertThat(antes.importeOriginal()).isEqualByComparingTo("424.80");
  assertThat(antes.importeVigente()).isEqualByComparingTo("318.60");
  assertThat(antes.dineroRecibidoJD()).isEqualByComparingTo("424.80");
  assertThat(antes.reembolsosRealizados()).isEqualByComparingTo("0");
  assertThat(antes.reembolsosPendientes()).isEqualByComparingTo("106.20");
  assertThat(antes.dineroNetoJD()).isEqualByComparingTo("424.80");
  assertThat(antes.saldoPorCobrarJD()).isEqualByComparingTo("0");
  assertThat(antes.contadoDeclarado()).isTrue();
  var d=devoluciones.listar(com.bomerp.cobranza.devolucion.entity.Devolucion.Estado.PENDIENTE,v.getCliente().getId()).getFirst();
  devoluciones.registrar(d.id(),new com.bomerp.cobranza.devolucion.dto.DevolucionRequestDTO(null,com.bomerp.cobranza.cobro.entity.Cobro.MetodoPago.TRANSFERENCIA,"REEMBOLSO-PRUEBA",null));
  var despues=resumenEconomico.deVenta(v.getId());
  assertThat(despues.reembolsosRealizados()).isEqualByComparingTo("106.20");
  assertThat(despues.reembolsosPendientes()).isEqualByComparingTo("0");
  assertThat(despues.dineroNetoJD()).isEqualByComparingTo("318.60");
  assertThat(c.getTotal()).isEqualByComparingTo("424.80");
 }
 @Test void resumenDeCreditoDevueltoSinAbonosConservaElSaldoSinInventarUnReembolso() {
  var c=factura(Venta.TipoPago.CREDITO);var v=c.getVenta();
  facturacion.emitirNotaParcial(c.getId(),request(v.getDetalles().getFirst().getId(),1,false),"lucy");
  var r=resumenEconomico.deVenta(v.getId());
  assertThat(r.saldoVenta()).isEqualByComparingTo("318.60");
  assertThat(r.dineroRecibidoJD()).isEqualByComparingTo("0");
  assertThat(r.reembolsosPendientes()).isEqualByComparingTo("0");
  assertThat(r.contadoDeclarado()).isFalse();
 }
 @Test void resumenSeparaConstanciasTributariasDeLoRecibidoEnJD() {
  var c=factura(Venta.TipoPago.CREDITO);var v=c.getVenta();v.setTipoDeduccion(Venta.TipoDeduccion.DETRACCION);v.setMontoDeduccion(new BigDecimal("42.48"));
  pagoHistorico(v,com.bomerp.cobranza.cobro.entity.Cobro.MetodoPago.TRANSFERENCIA,"382.32");
  var parcial=resumenEconomico.deVenta(v.getId());
  assertThat(parcial.saldoPorCobrarJD()).isEqualByComparingTo("0");
  assertThat(parcial.deduccionesPendientes()).isEqualByComparingTo("42.48");
  pagoHistorico(v,com.bomerp.cobranza.cobro.entity.Cobro.MetodoPago.DETRACCION,"42.48");
  var r=resumenEconomico.deVenta(v.getId());
  assertThat(r.pagosAplicados()).isEqualByComparingTo("424.80");
  assertThat(r.dineroRecibidoJD()).isEqualByComparingTo("382.32");
  assertThat(r.deduccionesRegistradas()).isEqualByComparingTo("42.48");
  assertThat(r.saldoVenta()).isEqualByComparingTo("0");
 }
 private void pagoHistorico(Venta v,com.bomerp.cobranza.cobro.entity.Cobro.MetodoPago metodo,String monto) {
  var cobro=new com.bomerp.cobranza.cobro.entity.Cobro();cobro.setCliente(v.getCliente());cobro.setFecha(java.time.LocalDate.now());cobro.setMoneda(v.getMoneda());cobro.setMetodoPago(metodo);cobro.abonar(v,new BigDecimal(monto));cobros.saveAndFlush(cobro);
 }
 @Test void contadoDeclaraSoloNetoYConservaLaConstanciaPendiente() {
  var c=factura(Venta.TipoPago.CONTADO);var v=c.getVenta();v.setTipoDeduccion(Venta.TipoDeduccion.DETRACCION);v.setMontoDeduccion(new BigDecimal("42.48"));
  var r=resumenEconomico.deVenta(v.getId());
  assertThat(r.contadoDeclarado()).isTrue();assertThat(r.desgloseDisponible()).isTrue();
  assertThat(r.dineroRecibidoJD()).isEqualByComparingTo("382.32");
  assertThat(r.dineroNetoJD()).isEqualByComparingTo("382.32");
  assertThat(r.deduccionesRegistradas()).isZero();assertThat(r.deduccionesPendientes()).isEqualByComparingTo("42.48");
  assertThat(r.saldoVenta()).isEqualByComparingTo("42.48");
 }
 @Test void ventaAnuladaSeMuestraConVigenteCeroYReembolsoPendiente() {
  var c=factura(Venta.TipoPago.CONTADO);var v=c.getVenta();ventas.anular(v.getId(),"Anulación de prueba económica","lucy");
  var r=resumenEconomico.deVenta(v.getId());
  assertThat(r.importeVigente()).isEqualByComparingTo("0");assertThat(r.saldoVenta()).isEqualByComparingTo("0");
  assertThat(r.reembolsosPendientes()).isEqualByComparingTo("424.80");
  assertThat(r.creditoDevoluciones().add(r.ajusteAnulacion())).isEqualByComparingTo(r.importeOriginal());
 }
 @Test void conservaOriginalReingresaSoloLoDevueltoYReduceElSaldo() throws Exception {
  var c=factura(Venta.TipoPago.CREDITO);var v=c.getVenta();var d=v.getDetalles().get(0);
  var r=request(d.getId(),1,true);var n=facturacion.emitirNotaParcial(c.getId(),r,"lucy");
  assertThat(n.total()).isEqualByComparingTo("106.20");
  assertThat(v.calcularTotal()).isEqualByComparingTo("424.80"); assertThat(d.getCantidad()).isEqualTo(4);
  assertThat(v.calcularTotalExigible()).isEqualByComparingTo("318.60");assertThat(d.getProducto().getStockActual()).isEqualTo(7);
  assertThat(cobranza.porCobrar(v.getCliente().getId()).get(0).saldo()).isEqualByComparingTo("318.60");
  assertThat(facturacion.emitirNotaParcial(c.getId(),r,"lucy").id()).isEqualTo(n.id());assertThat(notas.count()).isEqualTo(1);
  assertThat(d.getProducto().getStockActual()).isEqualTo(7);
  assertThat(facturacion.reingresosDeProducto(d.getProducto().getId())).hasSize(1);
  assertThatThrownBy(()->ventas.anular(v.getId(),"Anulación posterior a devolución","lucy")).hasMessageContaining("parciales");
  byte[] bytes=pdf.descargar(n.id()); java.nio.file.Files.createDirectories(java.nio.file.Path.of("target/revision-parciales"));
  java.nio.file.Files.write(java.nio.file.Path.of("target/revision-parciales/nota-parcial.pdf"),bytes);
  try(var reader=new com.lowagie.text.pdf.PdfReader(bytes)) {
   String texto=new com.lowagie.text.pdf.parser.PdfTextExtractor(reader).getTextFromPage(1);
   assertThat(texto).contains("07 - Devolución por ítem","106.20","90.00").doesNotContain("Anulación total");
  }
 }
 @Test void variasNotasNoSuperanLaCantidadYNoConfundenElEstadoDeLaVenta() {
  var c=factura(Venta.TipoPago.CREDITO);var d=c.getVenta().getDetalles().get(0);
  facturacion.emitirNotaParcial(c.getId(),request(d.getId(),2,true),"lucy");
  facturacion.emitirNotaParcial(c.getId(),request(d.getId(),2,false),"lucy");
  assertThat(notas.count()).isEqualTo(2); assertThat(c.getVenta().calcularTotalExigible()).isEqualByComparingTo("0");
  assertThat(c.getVenta().getEstado()).isEqualTo(Venta.EstadoVenta.REGISTRADA);
  assertThat(facturacion.estadosDeVentas(List.of(c.getVenta().getId())).get(0).notasCredito()).hasSize(2);
  assertThatThrownBy(()->facturacion.emitirNotaParcial(c.getId(),request(d.getId(),1,true),"lucy")).hasMessageContaining("disponible");
 }
 @Test void devuelveHastaElUltimoCentimoSinSuperarElTotalOriginal() {
  var c=factura(Venta.TipoPago.CREDITO);var d=c.getVenta().getDetalles().get(0);
  d.setPrecioUnitario(new BigDecimal("0.03"));d.setDescuentoPorcentaje(BigDecimal.ZERO); c.setTotal(c.getVenta().calcularTotal());
  BigDecimal suma=BigDecimal.ZERO;
  for(int i=0;i<4;i++) suma=suma.add(facturacion.emitirNotaParcial(c.getId(),request(d.getId(),1,false),"lucy").total());
  assertThat(suma).isEqualByComparingTo(c.getTotal());assertThat(c.getVenta().calcularTotalExigible()).isEqualByComparingTo("0");
 }
 @Test void cuotasPersistenAntesDeEmitirYSeMuestranEnCobranza() {
  var c=factura(Venta.TipoPago.CREDITO); var fecha=java.time.LocalDate.now();
  var plan=java.util.List.of(new com.bomerp.ventas.venta.entity.CuotaCredito(fecha.plusDays(30),new BigDecimal("212.40")),new com.bomerp.ventas.venta.entity.CuotaCredito(fecha.plusDays(60),new BigDecimal("212.40")));
  var p=c.getVenta().getDetalles().get(0).getProducto();
  var respuesta=ventas.registrarVentaDirecta(c.getVenta().getCliente().getId(),List.of(new VentaService.ItemVentaDTO(p.getId(),4,new BigDecimal("10"))),Venta.TipoPago.CREDITO,30,Venta.Moneda.SOLES,new BigDecimal("3.75"),"prueba","prueba",null,null,plan);
  var emitida=facturacion.emitirComprobanteParaVenta(respuesta.id());
  assertThat(emitida.getVenta().getCuotas()).hasSize(2);
  var cuenta=cobranza.porCobrar(c.getVenta().getCliente().getId()).stream().filter(x->x.ventaId().equals(respuesta.id())).findFirst().orElseThrow();
  assertThat(cuenta.cuotas()).hasSize(2);assertThat(cuenta.fechaLimitePago()).isEqualTo(fecha.plusDays(30));
 }
 @Test void reporteCobraSoloElArticuloConservadoYMarcaLaLineaDevuelta() throws Exception {
  var cliente=new Cliente();cliente.setTipo(Cliente.TipoCliente.EMPRESA);cliente.setNombreORazonSocial("Cliente prueba importes vigentes");cliente.setRuc("20100066603");clientes.save(cliente);
  var aire=new Producto();aire.setNombre("Aire acondicionado de prueba");aire.setSector(Producto.Sector.MATERIAL_SERVICIO);aire.setStockActual(10);aire.setCostoBase(new BigDecimal("1800"));aire.setMargenPorcentaje(BigDecimal.ZERO);aire.setMoneda(Producto.Moneda.SOLES);productos.save(aire);
  var aislante=new Producto();aislante.setNombre("Aislamiento de prueba");aislante.setSector(Producto.Sector.MATERIAL_SERVICIO);aislante.setStockActual(10);aislante.setCostoBase(new BigDecimal("13"));aislante.setMargenPorcentaje(BigDecimal.ZERO);aislante.setMoneda(Producto.Moneda.SOLES);productos.save(aislante);
  var venta=ventas.registrarVentaDirecta(cliente.getId(),List.of(new VentaService.ItemVentaDTO(aire.getId(),1,BigDecimal.ZERO),new VentaService.ItemVentaDTO(aislante.getId(),1,BigDecimal.ZERO)),Venta.TipoPago.CREDITO,30,Venta.Moneda.SOLES,new BigDecimal("3.75"),"prueba","prueba",null);
  var c=facturacion.emitirComprobanteParaVenta(venta.id());c.setEstadoSunat(Comprobante.EstadoSunat.ACEPTADO);
  var linea=c.getVenta().getDetalles().stream().filter(d->d.getProducto().getId().equals(aislante.getId())).findFirst().orElseThrow();
  facturacion.emitirNotaParcial(c.getId(),request(linea.getId(),1,true),"lucy");
  var antes=ventas.listar(null,null,null,cliente.getId()).get(0);
  assertThat(antes.total()).isEqualByComparingTo("2139.34");assertThat(antes.importeVigente()).isEqualByComparingTo("2124");
  assertThat(antes.pagosRegistrados()).isEqualByComparingTo("0");assertThat(antes.saldoPendiente()).isEqualByComparingTo("2124");
  cobranza.registrar(new com.bomerp.cobranza.cobro.dto.CobroRequestDTO(cliente.getId(),java.time.LocalDate.now(),Venta.Moneda.SOLES,com.bomerp.cobranza.cobro.entity.Cobro.MetodoPago.TRANSFERENCIA,"PRUEBA-VIGENTE-001",null,List.of(new com.bomerp.cobranza.cobro.dto.CobroRequestDTO.AbonoDTO(venta.id(),new BigDecimal("2124")))),"lucy");
  var despues=ventas.listar(null,null,null,cliente.getId()).get(0);
  assertThat(despues.pagosRegistrados()).isEqualByComparingTo("2124");assertThat(despues.saldoPendiente()).isEqualByComparingTo("0");
  var devuelta=despues.detalles().stream().filter(d->d.detalleId().equals(linea.getId())).findFirst().orElseThrow();
  assertThat(devuelta.cantidadDevuelta()).isEqualTo(1);assertThat(devuelta.cantidadVigente()).isZero();assertThat(devuelta.subtotalVigente()).isEqualByComparingTo("0");
  assertThat(ventas.reportePagina(null,null,null,cliente.getId(),0,20,null).resumen().get(0).montoTotal()).isEqualByComparingTo("2124");
  assertThat(c.getTotal()).isEqualByComparingTo("2139.34");assertThat(c.getVenta().getDetalles()).hasSize(2);
  var mes=java.time.LocalDate.now();var mensual=cierreMensual.obtener(mes.getYear(),mes.getMonthValue());
  var operativa=mensual.movimientos().stream().filter(f->f.tipo().equals("VENTA") && f.id().equals(venta.id())).findFirst().orElseThrow();
  assertThat(operativa.base()).isEqualByComparingTo("1800");assertThat(operativa.igv()).isEqualByComparingTo("324");assertThat(operativa.total()).isEqualByComparingTo("2124");
  assertThat(mensual.resumen().getFirst().ventasVigentes()).isEqualByComparingTo("2124");

  byte[] excel=reportes.exportarExcel(null,null,null,cliente.getId());
  try(var libro=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(excel))) {
   var hoja=libro.getSheet("Ventas");boolean encontro=false;
   for(var fila:hoja) if(fila.getCell(19)!=null && fila.getCell(19).getCellType()==org.apache.poi.ss.usermodel.CellType.NUMERIC) { assertThat(fila.getCell(19).getNumericCellValue()).isEqualTo(2124d);encontro=true; }
   assertThat(encontro).isTrue();
  }
 }
 @Test void contadoGeneraSoloElReembolsoParcialPendiente() {
  var c=factura(Venta.TipoPago.CONTADO);var d=c.getVenta().getDetalles().get(0);
  facturacion.emitirNotaParcial(c.getId(),request(d.getId(),1,true),"lucy");
  facturacion.emitirNotaParcial(c.getId(),request(d.getId(),1,true),"lucy");
  assertThat(devoluciones.listar(null,c.getVenta().getCliente().getId())).hasSize(2)
   .allSatisfy(x -> assertThat(x.monto()).isEqualByComparingTo("106.20"));
 }
 @Test void noAdmiteComprobanteRechazadoNiLineasAjenas() {
  var c=factura(Venta.TipoPago.CREDITO);
  assertThatThrownBy(()->facturacion.emitirNotaParcial(c.getId(),request(-1L,1,true),"lucy")).hasMessageContaining("pertenece");
  c.setEstadoSunat(Comprobante.EstadoSunat.RECHAZADO);
  assertThatThrownBy(()->facturacion.emitirNotaParcial(c.getId(),request(c.getVenta().getDetalles().get(0).getId(),1,true),"lucy")).hasMessageContaining("vigente");
 }

 @Test void cierreTotalConservaNotaStockYReembolsoYCancelaSoloLoPendiente() {
  var c=factura(Venta.TipoPago.CONTADO);var v=c.getVenta();var d=v.getDetalles().get(0);
  var n=facturacion.emitirNotaParcial(c.getId(),request(d.getId(),4,true),"lucy");
  notas.findById(n.id()).orElseThrow().setEstadoSunat(Comprobante.EstadoSunat.ACEPTADO);
  var pendiente=visita(v,com.bomerp.postventa.mantenimiento.entity.Mantenimiento.EstadoMantenimiento.PENDIENTE);
  var realizada=visita(v,com.bomerp.postventa.mantenimiento.entity.Mantenimiento.EstadoMantenimiento.REALIZADO);
  var programada=orden(v,pendiente,com.bomerp.servicios.orden.entity.OrdenTrabajo.Estado.PROGRAMADA);
  var terminada=orden(v,realizada,com.bomerp.servicios.orden.entity.OrdenTrabajo.Estado.REALIZADA);
  var reembolsos=devoluciones.listar(null,v.getCliente().getId());
  assertThat(reembolsos).hasSize(1);
  var cerrada=ventas.cerrarDevolucionTotal(v.getId(),"Cliente devolvió todos los equipos","lucy");
  assertThat(v.descripcionEstadoComercial()).isEqualTo("DEVUELTA TOTALMENTE");
  assertThat(v.descripcionCobro()).contains("COMPENSADO POR DEVOLUCIÓN");
  assertThat(facturacion.numeroNotaCreditoDeVenta(v.getId())).hasValue(n.serie()+"-"+n.numero());
  assertThat(cerrada.devueltaTotalmente()).isTrue();assertThat(cerrada.anuladoPor()).isEqualTo("lucy");
  assertThat(cerrada.fechaAnulacion()).isEqualTo(java.time.LocalDate.now());
  assertThat(v.getEstado()).isEqualTo(Venta.EstadoVenta.ANULADA);
  assertThat(pendiente.getEstado()).isEqualTo(com.bomerp.postventa.mantenimiento.entity.Mantenimiento.EstadoMantenimiento.CANCELADO);
  assertThat(programada.getEstado()).isEqualTo(com.bomerp.servicios.orden.entity.OrdenTrabajo.Estado.CANCELADA);
  assertThat(realizada.getEstado()).isEqualTo(com.bomerp.postventa.mantenimiento.entity.Mantenimiento.EstadoMantenimiento.REALIZADO);
  assertThat(terminada.getEstado()).isEqualTo(com.bomerp.servicios.orden.entity.OrdenTrabajo.Estado.REALIZADA);
  assertThat(d.getProducto().getStockActual()).isEqualTo(10);assertThat(notas.count()).isEqualTo(1);
  assertThat(devoluciones.listar(null,v.getCliente().getId())).isEqualTo(reembolsos);
  assertThat(kardex.kardex(d.getProducto().getId(),null,null).totalDevoluciones()).isEqualTo(4);
  assertThat(ventas.cerrarDevolucionTotal(v.getId(),"Otro intento del mismo cierre","lucy").devueltaTotalmente()).isTrue();
  assertThat(notas.count()).isEqualTo(1);assertThat(d.getProducto().getStockActual()).isEqualTo(10);
 }
 @Test void noCierraUnaVentaQueConservaProductos() {
  var c=factura(Venta.TipoPago.CREDITO);var d=c.getVenta().getDetalles().get(0);
  facturacion.emitirNotaParcial(c.getId(),request(d.getId(),1,true),"lucy");
  assertThatThrownBy(()->ventas.cerrarDevolucionTotal(c.getVenta().getId(),"Cierre de prueba incompleto","lucy")).hasMessageContaining("Todavía quedan");
  assertThat(c.getVenta().isDevueltaTotalmente()).isFalse();
 }
 @Test void noCierraSiLaNotaEstaPendienteORechazada() {
  var c=factura(Venta.TipoPago.CREDITO);var d=c.getVenta().getDetalles().get(0);
  var n=facturacion.emitirNotaParcial(c.getId(),request(d.getId(),4,true),"lucy");
  assertThatThrownBy(()->ventas.cerrarDevolucionTotal(c.getVenta().getId(),"Cierre por devolución total","lucy")).hasMessageContaining("aceptadas");
  notas.findById(n.id()).orElseThrow().setEstadoSunat(Comprobante.EstadoSunat.RECHAZADO);
  assertThatThrownBy(()->ventas.cerrarDevolucionTotal(c.getVenta().getId(),"Cierre por devolución total","lucy")).hasMessageContaining("aceptadas");
  assertThat(c.getVenta().getEstado()).isEqualTo(Venta.EstadoVenta.REGISTRADA);
 }
 private com.bomerp.postventa.mantenimiento.entity.Mantenimiento visita(Venta v,com.bomerp.postventa.mantenimiento.entity.Mantenimiento.EstadoMantenimiento estado) {
  var m=new com.bomerp.postventa.mantenimiento.entity.Mantenimiento();m.setVenta(v);m.setCliente(v.getCliente());m.setFechaProgramada(java.time.LocalDate.now().plusMonths(3));m.setEstado(estado);return mantenimientos.saveAndFlush(m);
 }
 private com.bomerp.servicios.orden.entity.OrdenTrabajo orden(Venta v,com.bomerp.postventa.mantenimiento.entity.Mantenimiento m,com.bomerp.servicios.orden.entity.OrdenTrabajo.Estado estado) {
  var o=new com.bomerp.servicios.orden.entity.OrdenTrabajo();o.setVenta(v);o.setCliente(v.getCliente());o.setMantenimientoId(m.getId());o.setTipo(com.bomerp.servicios.orden.entity.OrdenTrabajo.Tipo.MANTENIMIENTO);o.setEstado(estado);o.setFechaProgramada(m.getFechaProgramada());o.setTecnico("Técnico de prueba");o.setDescripcion("Visita de prueba de cierre");return ordenes.saveAndFlush(o);
 }
}
