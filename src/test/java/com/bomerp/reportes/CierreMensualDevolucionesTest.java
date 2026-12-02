package com.bomerp.reportes;
import com.bomerp.reportes.mensual.*;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.detalleventa.entity.DetalleVenta;
import com.bomerp.ventas.venta.service.*;
import com.bomerp.compras.compra.service.CompraService;
import com.bomerp.facturacion.facturacion.service.FacturacionService;
import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.facturacion.notacredito.entity.*;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.catalogo.producto.entity.Producto;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
class CierreMensualDevolucionesTest {
 @ParameterizedTest @EnumSource(value=Comprobante.AmbienteEmision.class,names={"PRODUCCION","BETA"})
 void descuentaSoloUnaVezYConservaComprobanteOriginal(Comprobante.AmbienteEmision ambiente) {
  var vs=mock(VentaService.class);var cs=mock(CompraService.class);var fs=mock(FacturacionService.class);
  var servicio=new CierreMensualService(vs,cs,fs);
  var cliente=new Cliente();cliente.setNombreORazonSocial("Cliente prueba devoluciones");
  var producto=new Producto();producto.setNombre("Aire");
  var v=new Venta();v.setId(490L);v.setCliente(cliente);v.setFechaVenta(LocalDate.of(2026,11,28));v.setMoneda(Venta.Moneda.SOLES);
  var aire=new DetalleVenta(producto,1,new BigDecimal("1800"));aire.setId(1L);v.getDetalles().add(aire);
  var aislamiento=new DetalleVenta(producto,1,new BigDecimal("13"));aislamiento.setId(2L);v.getDetalles().add(aislamiento);
  v.setCreditoDevoluciones(new BigDecimal("15.34"));
  var c=new Comprobante();c.setId(1L);c.setVenta(v);c.setSerie("F001");c.setNumero("15");c.setTotal(v.calcularTotal());c.setFechaEmision(v.getFechaVenta());c.setEstadoSunat(Comprobante.EstadoSunat.ACEPTADO);c.registrarAmbiente(ambiente);
  var n=new NotaCredito();n.setId(1L);n.setSerie("FC01");n.setNumero("8");n.setComprobanteReferencia(c);n.setCodigoMotivo("07");n.setTotal(new BigDecimal("15.34"));n.setEstadoSunat(Comprobante.EstadoSunat.ACEPTADO);n.setAmbienteEmision(ambiente);
  var l=new LineaNotaCredito();l.setDetalleVentaId(2L);l.setBase(new BigDecimal("13"));l.setCantidad(1);n.getLineas().add(l);
  when(vs.buscar(any(),any(),any(),any())).thenReturn(List.of(v));when(cs.buscar(any(),any(),any())).thenReturn(List.of());
  when(fs.comprobantesEntre(any(),any())).thenReturn(List.of(c));when(fs.notasEntre(any(),any())).thenReturn(List.of(n));
  when(fs.devolucionesDeVentas(any())).thenReturn(Map.of(2L,new ComprobantesDeVenta.DevolucionLinea(1,new BigDecimal("13"))));
  var r=servicio.obtener(2026,11);var resumen=r.resumen().getFirst();
  var fila=r.movimientos().stream().filter(f->f.tipo().equals("VENTA")).findFirst().orElseThrow();
  assertThat(fila.base()).isEqualByComparingTo("1800");assertThat(fila.igv()).isEqualByComparingTo("324");assertThat(fila.total()).isEqualByComparingTo("2124");
  assertThat(fila.detalles().get(1).total()).isZero();
  assertThat(fila.detalles().stream().map(CierreMensualService.Linea::total).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo(fila.total());
  var soloNota=servicio.seleccionar(r,r.movimientos().stream().filter(f->f.tipo().equals("NOTA_CREDITO")).findFirst().orElseThrow().detalles().stream().map(CierreMensualService.Linea::clave).toList());
  assertThat(soloNota.movimientos().getFirst().total()).isEqualByComparingTo("-15.34");
  assertThat(soloNota.resumen().getFirst().igvDocumentosNeto()).isEqualByComparingTo(ambiente==Comprobante.AmbienteEmision.PRODUCCION?"-2.34":"0");
  assertThat(resumen.ventasVigentes()).isEqualByComparingTo("2124");assertThat(resumen.igvVentasVigentes()).isEqualByComparingTo("324");
  assertThat(r.movimientos().stream().filter(f->f.tipo().equals("COMPROBANTE")).findFirst().orElseThrow().total()).isEqualByComparingTo("2139.34");
  assertThat(r.movimientos().stream().filter(f->f.tipo().equals("NOTA_CREDITO")).findFirst().orElseThrow().total()).isEqualByComparingTo("-15.34");
  assertThat(resumen.igvDocumentosNeto()).isEqualByComparingTo(ambiente==Comprobante.AmbienteEmision.PRODUCCION?"324":"0");
  assertThat(c.getTotal()).isEqualByComparingTo("2139.34");
  // Una devolución registrada después del mes actualiza el neto operativo; su nota no se adelanta de periodo fiscal.
  when(fs.notasEntre(any(),any())).thenReturn(List.of());
  var posterior=servicio.obtener(2026,11).resumen().getFirst();
  assertThat(posterior.ventasVigentes()).isEqualByComparingTo("2124");
  assertThat(posterior.igvDocumentosNeto()).isEqualByComparingTo(ambiente==Comprobante.AmbienteEmision.PRODUCCION?"326.34":"0");
  // Devolución completa: el bloque operativo queda en cero incluso antes del cierre comercial.
  v.setCreditoDevoluciones(new BigDecimal("2139.34"));
  when(fs.devolucionesDeVentas(any())).thenReturn(Map.of(1L,new ComprobantesDeVenta.DevolucionLinea(1,new BigDecimal("1800")),2L,new ComprobantesDeVenta.DevolucionLinea(1,new BigDecimal("13"))));
  var completa=servicio.obtener(2026,11).resumen().getFirst();assertThat(completa.ventasVigentes()).isZero();assertThat(completa.igvVentasVigentes()).isZero();
 }
}
