package com.bomerp.ventas.venta.event;

import com.bomerp.ventas.venta.entity.Venta;
import java.math.BigDecimal;

/** Ajuste comercial ya registrado dentro de la misma transacción de la nota. */
public record DevolucionParcialEvent(Long ventaId, Long clienteId, Venta.Moneda moneda,
                                    BigDecimal totalOriginal, BigDecimal totalExigible, boolean contado, BigDecimal contadoDeclarado) {
    public DevolucionParcialEvent(Long ventaId,Long clienteId,Venta.Moneda moneda,BigDecimal totalOriginal,
            BigDecimal totalExigible,boolean contado) {
        this(ventaId,clienteId,moneda,totalOriginal,totalExigible,contado,contado?totalOriginal:BigDecimal.ZERO);
    }
}
