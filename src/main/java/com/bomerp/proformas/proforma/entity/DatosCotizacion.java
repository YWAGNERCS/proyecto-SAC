package com.bomerp.proformas.proforma.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Lob;
import lombok.Getter;
import lombok.Setter;

/** Condiciones particulares de esta cotización; no alteran el catálogo ni registran pagos. */
@Embeddable @Getter @Setter
public class DatosCotizacion {
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name="cot_detraccion",length=30)
    private com.bomerp.catalogo.producto.entity.ClasificacionDetraccion clasificacionDetraccion;
    @Column(name="cot_porcentaje_detraccion",precision=5,scale=2)
    private java.math.BigDecimal porcentajeDetraccion;
    @Column(name="cot_atencion",length=150) private String atencion;
    @Column(name="cot_referencia",length=250) private String referencia;
    @Column(name="cot_alcance",length=2000) private String alcance;
    @Column(name="cot_exclusiones",length=2000) private String exclusiones;
    @Column(name="cot_plazo_entrega",length=250) private String plazoEntrega;
    @Column(name="cot_plazo_ejecucion",length=250) private String plazoEjecucion;
    @Column(name="cot_garantia",length=1000) private String garantia;
    @Column(name="cot_firmante",length=150) private String firmante;
    @Column(name="cot_cargo",length=100) private String cargo;
    @Lob @Column(name="cot_firma_imagen") private String firmaImagen;
}
