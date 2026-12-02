package com.bomerp.facturacion.notacredito.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;

/** Copia inmutable de la parte devuelta; no modifica las líneas del comprobante original. */
@Embeddable
@Getter @Setter
public class LineaNotaCredito {
    @Column(nullable = false) private Long detalleVentaId;
    @Column(nullable = false, length = 150) private String descripcion;
    @Column(nullable = false, length = 3) private String unidadMedida;
    @Column(nullable = false) private Integer cantidad;
    @Column(nullable = false, precision = 12, scale = 2) private BigDecimal base;
    @Column(nullable = false) private boolean reingresarStock;
}
