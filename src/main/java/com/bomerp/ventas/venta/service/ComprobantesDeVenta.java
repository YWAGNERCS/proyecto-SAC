package com.bomerp.ventas.venta.service;

import java.util.Optional;

/**
 * Lo que Ventas necesita saber de los comprobantes para sus reportes. Lo implementa Facturación
 * (inversión de dependencias, ADR-002): Ventas define qué necesita y no depende de Facturación.
 */
public interface ComprobantesDeVenta {

    /** "F001-00000012", o vacío si la venta no tiene comprobante. */
    Optional<String> numeroComprobanteDeVenta(Long ventaId);

    /** Número de la nota de crédito que anuló la venta, o vacío. */
    Optional<String> numeroNotaCreditoDeVenta(Long ventaId);
    /** La devolución completa está cubierta por notas con respuesta aceptada/observada. */
    default boolean devolucionTotalAcreditada(Long ventaId) { return false; }
    record DevolucionLinea(int cantidad, java.math.BigDecimal base, int cantidadReingresada) {
        public DevolucionLinea(int cantidad, java.math.BigDecimal base) { this(cantidad, base, cantidad); }
    }
    default java.util.Map<Long,DevolucionLinea> devolucionesDeVentas(java.util.List<Long> ventaIds) { return java.util.Map.of(); }
}
