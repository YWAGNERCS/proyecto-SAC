package com.bomerp.cobranza.resumen;

import com.bomerp.cobranza.cobro.repository.CobroRepository;
import com.bomerp.cobranza.cobro.service.CobranzaService;
import com.bomerp.cobranza.devolucion.entity.Devolucion;
import com.bomerp.cobranza.devolucion.repository.DevolucionRepository;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.venta.service.VentaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.List;

/** Lectura del movimiento económico. No modifica pagos, notas, deudas ni reembolsos. */
@Service
public class ResumenEconomicoService {
    private final VentaService ventas;
    private final CobranzaService cobranza;
    private final CobroRepository cobros;
    private final DevolucionRepository devoluciones;
    public ResumenEconomicoService(VentaService ventas, CobranzaService cobranza,
                                    CobroRepository cobros, DevolucionRepository devoluciones) {
        this.ventas=ventas;this.cobranza=cobranza;this.cobros=cobros;this.devoluciones=devoluciones;
    }
    public record Resumen(Long ventaId,Long clienteId,String moneda,
            BigDecimal importeOriginal,BigDecimal creditoDevoluciones,BigDecimal ajusteAnulacion,BigDecimal importeVigente,
            BigDecimal pagosAplicados,BigDecimal dineroRecibidoJD,BigDecimal deduccionesRegistradas,
            BigDecimal reembolsosRealizados,BigDecimal reembolsosPendientes,BigDecimal dineroNetoJD,
            BigDecimal saldoVenta,BigDecimal saldoPorCobrarJD,BigDecimal deduccionesPendientes,
            boolean contadoDeclarado,boolean desgloseDisponible) {}

    @Transactional(readOnly=true)
    public Resumen deVenta(Long id) {
        Venta v=ventas.obtenerPorIdPublico(id);
        BigDecimal movimientos=cobros.totalCobradoDeVenta(id);
        boolean contado=v.getTipoPago()==Venta.TipoPago.CONTADO && movimientos.signum()==0;
        BigDecimal aplicado=cobranza.pagosDeVentas(List.of(v)).getOrDefault(id,BigDecimal.ZERO);
        BigDecimal deducido=cobros.deduccionesRegistradasPorVenta(List.of(id)).stream()
                .map(fila->(BigDecimal)fila[1]).reduce(BigDecimal.ZERO,BigDecimal::add);
        boolean desglose=!(contado && v.getTipoDeduccion()!=Venta.TipoDeduccion.NINGUNA
                && v.getMontoDeduccion()!=null && v.getMontoDeduccion().signum()>0);
        BigDecimal recibido=desglose ? aplicado.subtract(deducido).max(BigDecimal.ZERO) : null;
        BigDecimal reembolsado=BigDecimal.ZERO, pendiente=BigDecimal.ZERO;
        for(Devolucion d:devoluciones.findByVenta_IdOrderByIdAsc(id)) {
            if(d.getEstado()==Devolucion.Estado.DEVUELTA) reembolsado=reembolsado.add(d.getMonto());
            else pendiente=pendiente.add(d.getMonto());
        }
        BigDecimal vigente=v.calcularImporteVigente();
        BigDecimal saldo=vigente.subtract(aplicado).max(BigDecimal.ZERO);
        BigDecimal deduccionPendiente=v.getTipoDeduccion()==Venta.TipoDeduccion.NINGUNA || v.getMontoDeduccion()==null ? BigDecimal.ZERO
                : v.getMontoDeduccion().subtract(deducido).max(BigDecimal.ZERO).min(saldo);
        return new Resumen(v.getId(),v.getCliente().getId(),v.getMoneda().name(),v.calcularTotal(),
                v.getCreditoDevoluciones(),v.getEstado()==Venta.EstadoVenta.ANULADA ? v.calcularTotalExigible() : BigDecimal.ZERO,vigente,aplicado,recibido,deducido,reembolsado,pendiente,
                recibido==null ? null : recibido.subtract(reembolsado),saldo,
                saldo.subtract(deduccionPendiente).max(BigDecimal.ZERO),deduccionPendiente,contado,desglose);
    }
}
