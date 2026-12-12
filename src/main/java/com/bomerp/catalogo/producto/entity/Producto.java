package com.bomerp.catalogo.producto.entity;

import com.bomerp.catalogo.categoria.entity.Categoria;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Producto/servicio que ofrece JD Refrigeración.
 * Cubre tanto equipos (climatización, refrigeración, ventilación forzada)
 * como materiales de servicio (tuberías, aislamiento, planchas galvanizadas).
 */
@Entity
@Table(name = "PRODUCTOS")
@Getter
@Setter
@NoArgsConstructor
public class Producto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Column(nullable = false, length = 150)
    private String nombre;

    @Column(length = 500)
    private String descripcion;

    /** Sector: equipos (CLIMATIZACION, REFRIGERACION, VENTILACION_FORZADA), MATERIAL_SERVICIO o SERVICIO (mano de obra) */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Sector sector;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_producto", length = 20)
    private TipoProducto tipoProducto;

    @ManyToOne
    @JoinColumn(name = "area_id")
    private com.bomerp.catalogo.area.AreaProducto area;

    @Column(name = "mantenimiento_preventivo")
    private Boolean mantenimientoPreventivo;

    public enum TipoProducto { EQUIPO, MATERIAL, SERVICIO }

    /** Compatibilidad con productos anteriores a la separación de tipo y área. */
    public TipoProducto getTipoProducto() {
        if (tipoProducto != null) return tipoProducto;
        if (sector == null) return null;
        return switch (sector) {
            case MATERIAL_SERVICIO -> TipoProducto.MATERIAL;
            case SERVICIO -> TipoProducto.SERVICIO;
            default -> TipoProducto.EQUIPO;
        };
    }


    @Enumerated(EnumType.STRING)
    @Column(name = "clasificacion_detraccion", length = 30)
    private com.bomerp.catalogo.producto.entity.ClasificacionDetraccion clasificacionDetraccion;

    @Column(name = "precio_venta_fijo", precision = 12, scale = 2)
    private BigDecimal precioVentaFijo;

    @Column(name = "costo_pendiente")
    private Boolean costoPendiente;

    /** Clave exclusiva de las altas importadas: impide duplicar al confirmar simultáneamente. */
    @Column(name = "clave_importacion", length = 64, unique = true)
    private String claveImportacion;

    /** Costo base, antes de aplicar el margen de ganancia */
    @NotNull
    @Column(name = "costo_base", nullable = false, precision = 12, scale = 2)
    private BigDecimal costoBase;

    /** Margen de ganancia como porcentaje, ej. 20 = 20% */
    @NotNull
    @Column(name = "margen_porcentaje", nullable = false, precision = 5, scale = 2)
    private BigDecimal margenPorcentaje;

    /** Moneda del costo base: SOLES o DOLARES */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Moneda moneda;

    /** Solo aplica a materiales de servicio; los equipos no manejan stock propio */
    @Column(name = "stock_actual")
    private Integer stockActual;

    @Column(name = "stock_minimo")
    private Integer stockMinimo;

    /** Equipos almacenados: opción explícita; null conserva el trabajo por pedido. */
    @Column(name="control_stock")
    private Boolean controlStock;

    @Column(name = "visible_en_catalogo", nullable = false)
    private boolean visibleEnCatalogo = true;

    /**
     * Categoría del catálogo (relación Categoría–Producto, S3).
     * Admite nulo solo por los productos registrados antes de esta relación;
     * al crear o editar por la API la categoría es obligatoria.
     */
    @ManyToOne
    @JoinColumn(name = "categoria_id")
    private Categoria categoria;

    /**
     * Costo de la última compra, sin IGV y en la moneda del producto (auditoría M1). Lo pone Compras al registrar
     * una compra; null si nunca se compró (o se compró en otra moneda sin tipo de cambio). No cambia el precio de
     * venta: sirve para el aviso "el precio de catálogo quedó por debajo" y para la rentabilidad.
     */
    @Column(name = "ultimo_costo_compra", precision = 12, scale = 2)
    private BigDecimal ultimoCostoCompra;

    @Column(name = "fecha_ultima_compra")
    private LocalDate fechaUltimaCompra;

    public enum Sector {
        CLIMATIZACION, REFRIGERACION, VENTILACION_FORZADA, MATERIAL_SERVICIO,
        /** Mano de obra (instalación, mantenimiento, reparación): sin stock; la detracción depende de su clasificación. */
        SERVICIO
    }

    public enum Moneda {
        SOLES, DOLARES
    }

    /**
     * Calcula el precio de venta aplicando el margen de ganancia
     * sobre el costo base. La misma lógica que Lisandro describió:
     * costo 1000, margen 20% -> precio final 1200.
     */
    public BigDecimal calcularPrecioVenta() {
        if (precioVentaFijo != null) return precioVentaFijo;
        BigDecimal margenDecimal = margenPorcentaje.divide(BigDecimal.valueOf(100));
        BigDecimal incremento = costoBase.multiply(margenDecimal);
        return costoBase.add(incremento);
    }

    /** El costo real de hoy: el de la última compra (sin IGV) si la hay; si no, el costo base del catálogo. */
    public BigDecimal costoVigente() {
        return ultimoCostoCompra != null ? ultimoCostoCompra : Boolean.TRUE.equals(costoPendiente) ? null : costoBase;
    }

    /**
     * Guarda el costo de una compra (sin IGV, en la moneda del producto) si es la más reciente: una compra con
     * fecha anterior a la última registrada no lo cambia.
     */
    public void registrarCostoDeCompra(BigDecimal costoSinIgv, LocalDate fechaCompra) {
        if (costoSinIgv == null || fechaCompra == null) return;
        if (fechaUltimaCompra == null || !fechaCompra.isBefore(fechaUltimaCompra)) {
            ultimoCostoCompra = costoSinIgv.setScale(2, java.math.RoundingMode.HALF_UP);
            fechaUltimaCompra = fechaCompra;
        }
    }

    /**
     * Solo los materiales de servicio llevan control estricto de stock: los equipos
     * se compran y venden por proyecto y no se almacenan (acuerdo con el cliente).
     * No es un getter (sin prefijo get/is), así que no se serializa ni se persiste.
     */
    public boolean controlaStock() {
        return getTipoProducto() == TipoProducto.MATERIAL
                || (esEquipo() && Boolean.TRUE.equals(controlStock));
    }

    /** Equipo que se instala en el local del cliente (puede registrarse como equipo instalado). */
    public boolean esEquipo() {
        return getTipoProducto() == TipoProducto.EQUIPO;
    }

    /** Equipo con mantenimiento preventivo (climatización y refrigeración). */
    public boolean requiereMantenimiento() {
        return esEquipo() && (mantenimientoPreventivo != null ? mantenimientoPreventivo
                : sector == Sector.CLIMATIZACION || sector == Sector.REFRIGERACION);
    }

    /** Etiqueta comercial para reportes; no expone el sector de compatibilidad. */
    public String descripcionTipoArea() {
        String tipo = getTipoProducto() == null ? "Sin tipo" : switch (getTipoProducto()) {
            case EQUIPO -> "Equipo"; case MATERIAL -> "Material"; case SERVICIO -> "Servicio";
        };
        return tipo + (area == null ? "" : " · " + area.getNombre());
    }

    /** Identifica mano de obra; la clasificación tributaria se valida por separado. */
    public boolean esServicio() {
        return getTipoProducto() == TipoProducto.SERVICIO;
    }
    @PreUpdate
    private void actualizarClaveImportacion() {
        if (claveImportacion != null) claveImportacion = com.bomerp.catalogo.ClaveCatalogo.hash(nombre);
    }
}
