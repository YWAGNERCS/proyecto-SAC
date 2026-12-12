package com.bomerp.ventas.venta.service;
public interface VencimientosDeVenta { java.util.List<Long> ventasConCuotasVencidas();
 default java.util.Map<Long,java.math.BigDecimal> pagosDeVentas(java.util.List<com.bomerp.ventas.venta.entity.Venta> ventas) { return java.util.Map.of(); }
 default java.math.BigDecimal pagoDirectoHasta(Long ventaId, java.time.LocalDate fecha) { return java.math.BigDecimal.ZERO; }
}
