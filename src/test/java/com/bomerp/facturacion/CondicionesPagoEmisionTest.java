package com.bomerp.facturacion;

import com.bomerp.facturacion.comprobante.entity.*;
import com.bomerp.ventas.venta.entity.*;
import com.bomerp.ventas.detalleventa.entity.DetalleVenta;
import com.bomerp.catalogo.producto.entity.Producto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class CondicionesPagoEmisionTest {
    private static final LocalDate HOY=LocalDate.now();
    private Venta venta() {
        var v=new Venta();v.setTipoPago(Venta.TipoPago.CREDITO);v.setFechaVenta(HOY);
        v.agregarDetalle(new DetalleVenta(new Producto(),4,new BigDecimal("200")));
        v.setMontoDeduccion(new BigDecimal("38"));
        v.pactarCuotas(List.of(new CuotaCredito(HOY.plusDays(1),new BigDecimal("302")),
                new CuotaCredito(HOY.plusMonths(1),new BigDecimal("302")),new CuotaCredito(HOY.plusMonths(2),new BigDecimal("302"))));
        return v;
    }
    @Test void excluyeLaCuotaPagadaSinCambiarElPlanComercial() {
        var v=venta();var pago=CondicionesPagoEmision.calcular(v,new BigDecimal("302"),HOY);
        assertThat(pago.pendiente()).isEqualByComparingTo("604");
        assertThat(pago.cuotas()).hasSize(2);
        assertThat(pago.cuotas().getFirst().getVencimiento()).isEqualTo(HOY.plusMonths(1));
        assertThat(v.cuotasPactadas()).hasSize(3);
    }
    @Test void conservaCentimosDelAbonoParcial() {
        var pago=CondicionesPagoEmision.calcular(venta(),new BigDecimal("350.25"),HOY);
        assertThat(pago.pendiente()).isEqualByComparingTo("555.75");
        assertThat(pago.cuotas().getFirst().getMonto()).isEqualByComparingTo("253.75");
        assertThat(pago.cuotas().getLast().getMonto()).isEqualByComparingTo("302");
    }
    @Test void netoCubiertoSeDeclaraContadoSinInventarCuotasCero() {
        var pago=CondicionesPagoEmision.calcular(venta(),new BigDecimal("906"),HOY);
        assertThat(pago.tipo()).isEqualTo(Venta.TipoPago.CONTADO);
        assertThat(pago.pendiente()).isZero();assertThat(pago.cuotas()).isEmpty();
    }
    @Test void noPosponeSilenciosamenteUnaCuotaVencidaPeroEliminaLasYaPagadas() {
        var v=venta();var posterior=HOY.plusDays(2);
        assertThatThrownBy(()->CondicionesPagoEmision.calcular(v,BigDecimal.ZERO,posterior)).hasMessageContaining("vencimientos anteriores");
        assertThat(CondicionesPagoEmision.calcular(v,new BigDecimal("302"),posterior).cuotas()).hasSize(2);
    }
    @Test void elComprobanteConservaLaInstantaneaAunqueCambienLosCobrosYElPlan() {
        var v=venta();var c=new Comprobante();c.setVenta(v);
        c.fijarCondicionesPago(CondicionesPagoEmision.calcular(v,new BigDecimal("302"),HOY));
        v.getCuotas().clear();v.setTipoPago(Venta.TipoPago.CONTADO);
        c.condicionesPago().cuotas().getFirst().setMonto(BigDecimal.ONE);
        assertThat(c.condicionesPago().pendiente()).isEqualByComparingTo("604");
        assertThat(c.condicionesPago().cuotas().getFirst().getMonto()).isEqualByComparingTo("302");
        assertThatThrownBy(()->c.fijarCondicionesPago(c.condicionesPago())).hasMessageContaining("ya están fijadas");
    }
}
