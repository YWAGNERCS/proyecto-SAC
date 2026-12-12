package com.bomerp.ventas.tributos;

import com.bomerp.catalogo.producto.entity.ClasificacionDetraccion;
import com.bomerp.config.ReglaNegocioException;

/** Lo declarado por el vendedor sobre esta operación, no una clasificación inferida del nombre. */
public enum TrabajoContratado {
    SOLO_BIENES, INSTALACION, VENTA_CON_INSTALACION_ACCESORIA,
    MANTENIMIENTO_AIRE_ACONDICIONADO, MANTENIMIENTO, ALQUILER, OTRO_SERVICIO;

    public static void validar(TrabajoContratado trabajo, ClasificacionDetraccion clase) {
        if (trabajo == null) {
            throw new ReglaNegocioException("Indique qué incluye la venta antes de continuar. Vuelva a revisar la operación.");
        }
        boolean coincide = switch(trabajo) {
            case SOLO_BIENES -> clase == ClasificacionDetraccion.NO_SUJETO;
            case VENTA_CON_INSTALACION_ACCESORIA -> clase == ClasificacionDetraccion.NO_SUJETO;
            case MANTENIMIENTO_AIRE_ACONDICIONADO -> clase == ClasificacionDetraccion.CONSTRUCCION;
            case MANTENIMIENTO -> clase == ClasificacionDetraccion.MANTENIMIENTO_REPARACION;
            case ALQUILER -> clase == ClasificacionDetraccion.ARRENDAMIENTO;
            case INSTALACION -> clase == ClasificacionDetraccion.CONSTRUCCION;
            case OTRO_SERVICIO -> clase != null && switch(clase) {
                case OTROS_SERVICIOS_EMPRESARIALES, DEMAS_SERVICIOS, INTERMEDIACION_LABORAL,
                        MOVIMIENTO_CARGA, COMISION_MERCANTIL, FABRICACION_ENCARGO,
                        TRANSPORTE_PERSONAS, BENEFICIO_MINERALES -> true;
                default -> false;
            };
        };
        if (!coincide) throw new ReglaNegocioException(trabajo == INSTALACION
                ? "Falta confirmar si se contrató una instalación integral de aire acondicionado o una venta de equipo con instalación complementaria. Revise la operación antes de continuar."
                : "La clasificación de detracción no coincide con el trabajo contratado. Revise qué incluye la venta.");
    }
}
