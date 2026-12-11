package com.bomerp.ventas.tributos;

import com.bomerp.catalogo.producto.entity.ClasificacionDetraccion;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity @Table(name="TASAS_DETRACCION") @Getter @Setter
public class TasaDetraccion {
    @Id @Enumerated(EnumType.STRING) @Column(length=30) private ClasificacionDetraccion clasificacion;
    @Column(nullable=false,precision=5,scale=2) private BigDecimal porcentaje;
    @Version private Long version;
    @Column(name="actualizado_por",length=100) private String actualizadoPor;
    @Column(name="fecha_actualizacion") private LocalDateTime fechaActualizacion;
}
