package com.bomerp.ventas.venta.dto;
import com.bomerp.ventas.venta.entity.Venta;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record VentaResponseDTO(
        Long id,
        Long clienteId,
        String clienteNombre,
        Long proformaOrigenId,
        LocalDate fechaVenta,
        String tipoPago,
        String estado,
        String estadoPago,
        LocalDate fechaLimitePago,
        String moneda,
        BigDecimal tipoCambio,
        BigDecimal subtotal,
        BigDecimal igv,
        BigDecimal total,
        Long comprobanteId,
        String registradoPor,
        String tipoDeduccion,
        BigDecimal porcentajeDeduccion,
        BigDecimal montoDeduccion,
        BigDecimal netoACobrar,
        List<DetalleResponseDTO> detalles,
        LocalDate fechaAnulacion,
        String anuladoPor,
        String motivoAnulacion,
        BigDecimal creditoDevoluciones,
        boolean devueltaTotalmente,
        BigDecimal importeVigente,
        BigDecimal pagosRegistrados,
        BigDecimal saldoPendiente,
        String origenImportacion
) {
    public record DetalleResponseDTO(
            String productoNombre,
            Integer cantidad,
            BigDecimal precioUnitario,
            BigDecimal descuentoPorcentaje,
            BigDecimal subtotalDetalle,
            /** Precio editado al registrar (auditoría M1): el de catálogo, quién y por qué; null = de catálogo. */
            BigDecimal precioCatalogo,
            String precioEditadoPor,
            String motivoPrecio,
            Long detalleId,
            int cantidadDevuelta,
            int cantidadVigente,
            BigDecimal subtotalVigente
    ) {}

    private static com.bomerp.ventas.venta.service.ComprobantesDeVenta.DevolucionLinea devuelta(
            java.util.Map<Long,com.bomerp.ventas.venta.service.ComprobantesDeVenta.DevolucionLinea> mapa,Long id) {
        return id==null ? new com.bomerp.ventas.venta.service.ComprobantesDeVenta.DevolucionLinea(0,BigDecimal.ZERO)
                : mapa.getOrDefault(id,new com.bomerp.ventas.venta.service.ComprobantesDeVenta.DevolucionLinea(0,BigDecimal.ZERO));
    }
    public static VentaResponseDTO desdeEntidad(Venta v) { return desdeEntidad(v, java.util.Map.of(), null); }
    public static VentaResponseDTO desdeEntidad(Venta v,
            java.util.Map<Long,com.bomerp.ventas.venta.service.ComprobantesDeVenta.DevolucionLinea> devueltas, BigDecimal pagado) {
        List<DetalleResponseDTO> detalles = v.getDetalles().stream()
                .map(d -> new DetalleResponseDTO(
                        d.getDescripcion(),
                        d.getCantidad(),
                        d.getPrecioUnitario(),
                        d.getDescuentoPorcentaje(),
                        d.calcularSubtotalDetalle(),
                        d.getPrecioCatalogo(),
                        d.getPrecioEditadoPor(),
                        d.getMotivoPrecio(),d.getId(),
                        devuelta(devueltas,d.getId()).cantidad(),
                        v.getEstado()==Venta.EstadoVenta.REGISTRADA ? Math.max(0,d.getCantidad()-devuelta(devueltas,d.getId()).cantidad()) : 0,
                        v.getEstado()==Venta.EstadoVenta.REGISTRADA ? d.calcularSubtotalDetalle().subtract(devuelta(devueltas,d.getId()).base()).max(BigDecimal.ZERO) : BigDecimal.ZERO))
                .toList();

        return new VentaResponseDTO(
                v.getId(),
                v.getCliente().getId(),
                v.getCliente().getNombreORazonSocial(),
                v.getProformaOrigen() != null ? v.getProformaOrigen().getId() : null,
                v.getFechaVenta(),
                v.getTipoPago().name(),
                v.getEstado().name(),
                pagado!=null && v.getEstado()==Venta.EstadoVenta.REGISTRADA
                    ? (v.calcularTotalExigible().compareTo(pagado)<=0 ? "PAGADO"
                        : v.getEstadoPago()==Venta.EstadoPago.ATRASADO ? "ATRASADO" : "PENDIENTE")
                    : v.getEstadoPago().name(),
                v.getFechaLimitePago(),
                v.getMoneda().name(),
                v.getTipoCambio(),
                v.calcularSubtotal(),
                v.calcularIgv(),
                v.calcularTotal(),
                v.getComprobanteId(),
                v.getVendedorNombre(),
                v.getTipoDeduccion().name(),
                v.getPorcentajeDeduccion(),
                v.getMontoDeduccion(),
                v.calcularNetoACobrar(),
                detalles,
                v.getFechaAnulacion(),
                v.getAnuladoPor(),
                v.getMotivoAnulacion(), v.getCreditoDevoluciones(), v.isDevueltaTotalmente(), v.calcularImporteVigente(),pagado,
                pagado==null ? null : v.calcularImporteVigente().subtract(pagado).max(BigDecimal.ZERO), v.getOrigenImportacion()
        );
    }
}
