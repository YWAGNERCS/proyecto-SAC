package com.bomerp.facturacion.comprobante.entity;

import com.bomerp.config.ReglaNegocioException;
import com.bomerp.ventas.venta.entity.CuotaCredito;
import com.bomerp.ventas.venta.entity.Venta;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Condiciones tributarias al emitir; no altera el cronograma comercial de la venta. */
public record CondicionesPagoEmision(Venta.TipoPago tipo, BigDecimal pendiente, BigDecimal pagadoAntes,
                                     List<CuotaCredito> cuotas) {
    public CondicionesPagoEmision {
        cuotas=copiar(cuotas);
    }
    @Override public List<CuotaCredito> cuotas() { return copiar(cuotas); }
    private static List<CuotaCredito> copiar(List<CuotaCredito> cuotas) {
        return cuotas.stream().map(c->new CuotaCredito(c.getVencimiento(),c.getMonto())).toList();
    }
    public LocalDate vencimiento() { return cuotas.isEmpty()?null:cuotas.getLast().getVencimiento(); }

    public static CondicionesPagoEmision calcular(Venta venta,BigDecimal recibido,LocalDate emision) {
        if(venta.getTipoPago()!=Venta.TipoPago.CREDITO)
            return new CondicionesPagoEmision(Venta.TipoPago.CONTADO,BigDecimal.ZERO,BigDecimal.ZERO,List.of());
        BigDecimal neto=venta.calcularNetoACobrar();
        BigDecimal pagado=recibido.max(BigDecimal.ZERO).min(neto);
        var cuotas=venta.saldoCuotas(pagado,emision).stream().filter(c->c.pendiente().signum()>0)
                .map(c->new CuotaCredito(c.vencimiento(),c.pendiente())).toList();
        BigDecimal pendiente=cuotas.stream().map(CuotaCredito::getMonto).reduce(BigDecimal.ZERO,BigDecimal::add);
        if(pendiente.signum()==0)
            return new CondicionesPagoEmision(Venta.TipoPago.CONTADO,BigDecimal.ZERO,pagado,List.of());
        LocalDate anterior=null;
        for(var cuota:cuotas) {
            if(cuota.getVencimiento()==null || cuota.getVencimiento().isBefore(emision)
                    || anterior!=null&&!cuota.getVencimiento().isAfter(anterior))
                throw new ReglaNegocioException("Hay cuotas pendientes con vencimientos anteriores a la emisión o fuera de orden. Revise el acuerdo de pago antes de emitir; no se cambiarán las fechas automáticamente.");
            anterior=cuota.getVencimiento();
        }
        return new CondicionesPagoEmision(Venta.TipoPago.CREDITO,pendiente,pagado,cuotas);
    }

    /** Documentos antiguos sin instantánea: conservar las condiciones originales, sin leer cobros actuales. */
    public static CondicionesPagoEmision original(Venta venta) {
        return new CondicionesPagoEmision(venta.getTipoPago(),
                venta.getTipoPago()==Venta.TipoPago.CREDITO?venta.calcularNetoACobrar():BigDecimal.ZERO,
                BigDecimal.ZERO,venta.cuotasPactadas());
    }
}
