package com.bomerp.catalogo.producto.dto;

import com.bomerp.catalogo.producto.entity.Producto;

import java.math.BigDecimal;

/**
 * Producto para el panel administrativo, con su categoría aplanada (id y nombre):
 * se evita devolver la entidad Categoria completa y cualquier ciclo de serialización.
 */
public record ProductoResponseDTO(
        Long id,
        String nombre,
        String descripcion,
        Long categoriaId,
        String categoriaNombre,
        String sector,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        BigDecimal costoBase,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        BigDecimal margenPorcentaje,
        BigDecimal precioVenta,
        String moneda,
        Integer stockActual,
        Integer stockMinimo,
        boolean visibleEnCatalogo,
        /** Costo de la última compra, sin IGV y en la moneda del producto (null = nunca se compró). */
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        BigDecimal ultimoCostoCompra,
        java.time.LocalDate fechaUltimaCompra,
        com.bomerp.catalogo.producto.entity.ClasificacionDetraccion clasificacionDetraccion,
        Producto.TipoProducto tipoProducto,
        Long areaId,
        String areaNombre,
        boolean mantenimientoPreventivo,
        BigDecimal precioVentaFijo,
        boolean costoPendiente,
        boolean controlStock
) {
    public ProductoResponseDTO sinCostos() {
        return new ProductoResponseDTO(id,nombre,descripcion,categoriaId,categoriaNombre,sector,null,null,
                precioVenta,moneda,stockActual,stockMinimo,visibleEnCatalogo,null,fechaUltimaCompra,
                clasificacionDetraccion,tipoProducto,areaId,areaNombre,mantenimientoPreventivo,precioVentaFijo,costoPendiente,controlStock);
    }

    public static ProductoResponseDTO desdeEntidad(Producto p) {
        return new ProductoResponseDTO(
                p.getId(),
                p.getNombre(),
                p.getDescripcion(),
                p.getCategoria() != null ? p.getCategoria().getId() : null,
                p.getCategoria() != null ? p.getCategoria().getNombre() : null,
                p.getSector().name(),
                Boolean.TRUE.equals(p.getCostoPendiente()) ? null : p.getCostoBase(),
                p.getMargenPorcentaje(),
                p.calcularPrecioVenta(),
                p.getMoneda().name(),
                p.getStockActual(),
                p.getStockMinimo(),
                p.isVisibleEnCatalogo(),
                p.getUltimoCostoCompra(),
                p.getFechaUltimaCompra(),
                p.getClasificacionDetraccion(),
                p.getTipoProducto(),
                p.getArea() != null ? p.getArea().getId() : null,
                p.getArea() != null ? p.getArea().getNombre() : null,
                p.requiereMantenimiento(),
                p.getPrecioVentaFijo(),
                Boolean.TRUE.equals(p.getCostoPendiente()),
                p.controlaStock()
        );
    }
}
