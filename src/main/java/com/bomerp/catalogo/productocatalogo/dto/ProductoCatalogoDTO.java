package com.bomerp.catalogo.productocatalogo.dto;
import com.bomerp.catalogo.producto.entity.Producto;

import java.math.BigDecimal;

/**
 * DTO (Data Transfer Object) para el catálogo público.
 *
 * Importante: el catálogo público NO debe exponer el costo base
 * ni el margen de ganancia (eso es información interna del negocio).
 * Solo se muestra el precio final ya calculado.
 */
public record ProductoCatalogoDTO(
        Long id,
        String nombre,
        String descripcion,
        String sector,
        String categoria,
        BigDecimal precioVenta,
        String moneda,
        Producto.TipoProducto tipoProducto,
        String areaNombre
) {
    public static ProductoCatalogoDTO desdeEntidad(Producto producto) {
        return new ProductoCatalogoDTO(
                producto.getId(),
                producto.getNombre(),
                producto.getDescripcion(),
                producto.getSector().name(),
                producto.getCategoria() != null ? producto.getCategoria().getNombre() : null,
                producto.calcularPrecioVenta(),
                producto.getMoneda().name(),
                producto.getTipoProducto(),
                producto.getArea() != null ? producto.getArea().getNombre() : null
        );
    }
}
