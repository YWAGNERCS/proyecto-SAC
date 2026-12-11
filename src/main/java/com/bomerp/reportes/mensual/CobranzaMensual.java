package com.bomerp.reportes.mensual;

import com.bomerp.cobranza.resumen.ResumenEconomicoService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Estado actual de las ventas del periodo. No es un flujo de caja por fecha de cobro ni un cierre congelado. */
public final class CobranzaMensual {
    private CobranzaMensual() {}
    public record Linea(Long ventaId,LocalDate fechaVenta,String cliente,ResumenEconomicoService.Resumen importes) {}
    public record Total(String moneda,BigDecimal ventas,BigDecimal constancias,BigDecimal recibidoJD,
                        BigDecimal pendienteJD,BigDecimal constanciasPendientes,BigDecimal saldoPendiente,
                        BigDecimal reembolsosPendientes,BigDecimal reembolsosRealizados,int ventasSinDesglose) {}
    public record Resumen(List<Total> totales,List<Linea> ventas) {}

    public static Resumen calcular(List<Linea> ventas) {
        var totales=ventas.stream().map(l->l.importes().moneda()).distinct().sorted().map(moneda->{
            var importes=ventas.stream().map(Linea::importes).filter(r->r.moneda().equals(moneda)).toList();
            BigDecimal total=BigDecimal.ZERO,constancias=BigDecimal.ZERO,recibido=BigDecimal.ZERO,pendiente=BigDecimal.ZERO,
                    porAcreditar=BigDecimal.ZERO,saldo=BigDecimal.ZERO,porDevolver=BigDecimal.ZERO,devuelto=BigDecimal.ZERO;
            int sinDesglose=0;
            for(var r:importes) {
                total=total.add(r.importeVigente());constancias=constancias.add(r.deduccionesRegistradas());
                if(r.dineroRecibidoJD()==null)sinDesglose++; else recibido=recibido.add(r.dineroRecibidoJD());
                pendiente=pendiente.add(r.saldoPorCobrarJD());porAcreditar=porAcreditar.add(r.deduccionesPendientes());
                saldo=saldo.add(r.saldoVenta());porDevolver=porDevolver.add(r.reembolsosPendientes());devuelto=devuelto.add(r.reembolsosRealizados());
            }
            return new Total(moneda,total,constancias,sinDesglose>0?null:recibido,pendiente,porAcreditar,saldo,porDevolver,devuelto,sinDesglose);
        }).toList();
        return new Resumen(totales,List.copyOf(ventas));
    }
}
