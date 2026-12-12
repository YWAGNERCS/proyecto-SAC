package com.bomerp.catalogo.producto.entity;

import java.math.BigDecimal;

/** Servicios del anexo 3 compatibles con la emisión gravada de SGE-JD. */
public enum ClasificacionDetraccion {
    MANTENIMIENTO_REPARACION("020", "12"),
    OTROS_SERVICIOS_EMPRESARIALES("022", "12"),
    DEMAS_SERVICIOS("037", "12"),
    CONSTRUCCION("030", "4"),
    ARRENDAMIENTO("019", "10"),
    INTERMEDIACION_LABORAL("012", "12"),
    MOVIMIENTO_CARGA("021", "10"),
    COMISION_MERCANTIL("024", "10"),
    FABRICACION_ENCARGO("025", "10"),
    TRANSPORTE_PERSONAS("026", "10"),
    BENEFICIO_MINERALES("044", "12"),
    NO_SUJETO(null, "0");

    private final String codigo;
    private final BigDecimal porcentaje;
    ClasificacionDetraccion(String codigo, String porcentaje) {
        this.codigo = codigo;
        this.porcentaje = new BigDecimal(porcentaje);
    }
    public String codigo() { return codigo; }
    public BigDecimal porcentaje() { return porcentaje; }
}
