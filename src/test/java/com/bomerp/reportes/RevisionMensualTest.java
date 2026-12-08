package com.bomerp.reportes;

import com.bomerp.reportes.mensual.*;
import com.bomerp.compras.compra.entity.Compra;
import com.bomerp.compras.compra.service.CompraService;
import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.proveedores.proveedor.entity.Proveedor;
import com.bomerp.facturacion.facturacion.service.FacturacionService;
import com.bomerp.ventas.venta.service.VentaService;
import com.bomerp.config.ReglaNegocioException;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

class RevisionMensualTest {
    final RevisionDocumentoRepository rr=mock(RevisionDocumentoRepository.class);
    final SaldoAnteriorRepository sr=mock(SaldoAnteriorRepository.class);
    final CompraService cs=mock(CompraService.class);
    final FacturacionService fs=mock(FacturacionService.class);
    final RevisionMensualService service=new RevisionMensualService(rr,sr,cs,fs);
    Compra compra(){var c=new Compra();c.setId(1L);c.setFechaCompra(LocalDate.of(2026,10,5));c.setProveedor(new Proveedor());c.setMoneda(Producto.Moneda.SOLES);c.fijarTotalConIgv(new BigDecimal("118"));return c;}
    void preparar(){var c=compra();when(cs.buscarPorId(1L)).thenReturn(Optional.of(c));when(cs.buscar(any(),any(),any())).thenReturn(List.of(c));when(fs.notasEntre(any(),any())).thenReturn(List.of());when(rr.findAll()).thenReturn(List.of());when(rr.findById(any())).thenReturn(Optional.empty());}
    @Test void validaCreditoPeriodoSustentoYNoReemplazaOtraRevision(){
        preparar();
        assertThatThrownBy(()->service.guardar("COMPRA:1",new RevisionMensualService.Revision("2026-09","VALIDADO",BigDecimal.ONE,"Validado",null),"lucy")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->service.guardar("COMPRA:1",new RevisionMensualService.Revision("2026-11","VALIDADO",new BigDecimal("19"),"Validado",null),"lucy")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->service.guardar("COMPRA:1",new RevisionMensualService.Revision("2026-11","VALIDADO",BigDecimal.ONE,"",null),"lucy")).isInstanceOf(IllegalArgumentException.class);
        var existente=new RevisionDocumentoMensual();existente.setVersion(2L);when(rr.findById("COMPRA:1")).thenReturn(Optional.of(existente));
        assertThatThrownBy(()->service.guardar("COMPRA:1",new RevisionMensualService.Revision("2026-11","VALIDADO",BigDecimal.ONE,"Validado",1L),"lucy")).isInstanceOf(ReglaNegocioException.class);
        verify(rr,never()).saveAndFlush(any());
    }
    @Test void compraAnteriorSeAsignaUnaVezYConservaFechaOriginal(){
        var c=compra();var rev=new RevisionDocumentoMensual();rev.setClave("COMPRA:1");rev.setPeriodo("2026-11");rev.setEstadoCredito("VALIDADO");rev.setCreditoValidado(new BigDecimal("18"));rev.setSustento("Conciliado con Lucy");
        var vs=mock(VentaService.class);var rs=mock(RevisionMensualService.class);
        when(rs.revisiones()).thenReturn(Map.of(rev.getClave(),rev));when(rs.saldo(any())).thenReturn(new RevisionMensualService.Saldo("2026-11",BigDecimal.ZERO,BigDecimal.ZERO,"",null,null));
        when(cs.buscar(LocalDate.of(2026,10,1),LocalDate.of(2026,10,31),null)).thenReturn(List.of(c));
        when(cs.buscar(LocalDate.of(2026,11,1),LocalDate.of(2026,11,30),null)).thenReturn(List.of());when(cs.buscarPorId(1L)).thenReturn(Optional.of(c));
        var cierre=new CierreMensualService(vs,cs,fs,rs);
        assertThat(cierre.obtener(2026,10).movimientos()).isEmpty();
        var noviembre=cierre.obtener(2026,11);assertThat(noviembre.movimientos()).hasSize(1);assertThat(noviembre.movimientos().getFirst().fecha()).isEqualTo(c.getFechaCompra());
        assertThat(noviembre.fiscal().totales().getFirst().creditoValidado()).isEqualByComparingTo("18");
    }
    @Test void saldosNegativosYVersionAntiguaNoSeGuardan(){
        assertThatThrownBy(()->service.guardarSaldo("2026-11",new RevisionMensualService.Saldo("2026-11",new BigDecimal("-1"),BigDecimal.ZERO,"Validado",null,null),"lucy")).isInstanceOf(IllegalArgumentException.class);
        var s=new SaldoAnteriorMensual();s.setVersion(1L);when(sr.findById("2026-11")).thenReturn(Optional.of(s));
        assertThatThrownBy(()->service.guardarSaldo("2026-11",new RevisionMensualService.Saldo("2026-11",BigDecimal.ZERO,BigDecimal.ZERO,"Validado",null,0L),"lucy")).isInstanceOf(ReglaNegocioException.class);
        verify(sr,never()).saveAndFlush(any());
    }
    @Test void notaAnteriorSeDescuentaSoloEnPeriodoRevisado(){
        var v=new com.bomerp.ventas.venta.entity.Venta();v.setMoneda(com.bomerp.ventas.venta.entity.Venta.Moneda.SOLES);
        var producto=new Producto();producto.setNombre("Servicio");
        v.getDetalles().add(new com.bomerp.ventas.detalleventa.entity.DetalleVenta(producto,1,new BigDecimal("100")));
        var c=new com.bomerp.facturacion.comprobante.entity.Comprobante();c.setVenta(v);c.setSerie("F001");c.setNumero("1");
        var n=new com.bomerp.facturacion.notacredito.entity.NotaCredito();n.setId(9L);n.setComprobanteReferencia(c);n.setSerie("FC01");n.setNumero("1");n.setFechaEmision(LocalDate.of(2026,10,5));n.setTotal(new BigDecimal("118"));
        n.setEstadoSunat(com.bomerp.facturacion.comprobante.entity.Comprobante.EstadoSunat.ACEPTADO);
        n.setAmbienteEmision(com.bomerp.facturacion.comprobante.entity.Comprobante.AmbienteEmision.PRODUCCION);
        var rev=new RevisionDocumentoMensual();rev.setClave("NOTA_CREDITO:9");rev.setPeriodo("2026-11");rev.setEstadoCredito("NO_APLICA");rev.setCreditoValidado(BigDecimal.ZERO);
        var vs=mock(VentaService.class);var rs=mock(RevisionMensualService.class);
        when(rs.revisiones()).thenReturn(Map.of(rev.getClave(),rev));when(rs.saldo(any())).thenReturn(new RevisionMensualService.Saldo("2026-11",BigDecimal.ZERO,BigDecimal.ZERO,"",null,null));
        when(fs.notasEntre(LocalDate.of(2026,10,1),LocalDate.of(2026,10,31))).thenReturn(List.of(n));
        when(fs.notasPorIds(List.of(9L))).thenReturn(List.of(n));
        var cierre=new CierreMensualService(vs,cs,fs,rs);
        assertThat(cierre.obtener(2026,10).movimientos()).isEmpty();
        var mes=cierre.obtener(2026,11);assertThat(mes.movimientos()).hasSize(1);
        assertThat(mes.fiscal().totales().getFirst().igvVentas()).isEqualByComparingTo("-18");
        assertThat(mes.fiscal().totales().getFirst().saldoIgvSiguiente()).isEqualByComparingTo("18");
    }
}
