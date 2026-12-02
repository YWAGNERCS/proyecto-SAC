package com.bomerp.ventas.venta.event;
/** Cierre sin nueva devolución de stock, dinero ni emisión fiscal. */
public record VentaDevueltaTotalEvent(Long ventaId, String motivo) {}
