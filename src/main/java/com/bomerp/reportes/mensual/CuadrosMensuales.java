package com.bomerp.reportes.mensual;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Modelo de control solicitado por Lucy: no determina ni presenta una declaración. */
public final class CuadrosMensuales {
    private CuadrosMensuales() {}
    public static final BigDecimal TASA_MODELO = new BigDecimal("1.0000");

    public record Cuadro(String moneda, BigDecimal ventasConIgv, BigDecimal comprasConIgv,
                         BigDecimal diferenciaComercial, BigDecimal ingresosNetos, BigDecimal igvVentas,
                         BigDecimal igvCompras, BigDecimal diferenciaIgv, BigDecimal igvEstimadoAPagar,
                         BigDecimal saldoIgvFavor, BigDecimal tasaRentaPorcentaje, BigDecimal rentaSinRedondear,
                         BigDecimal rentaEstimada, BigDecimal totalEstimado, boolean estimacionParcial) {}

    public static BigDecimal validarTasa(BigDecimal tasa) {
        BigDecimal valor = tasa == null ? TASA_MODELO : tasa;
        if (valor.signum() < 0 || valor.compareTo(new BigDecimal("100")) > 0 || valor.scale() > 4)
            throw new IllegalArgumentException("La tasa de renta debe estar entre 0 y 100 %, con hasta cuatro decimales.");
        return valor.setScale(4, RoundingMode.UNNECESSARY);
    }

    public static List<Cuadro> calcular(List<CierreMensualService.Resumen> resumen, BigDecimal tasa) {
        var porcentaje = validarTasa(tasa);
        boolean hayDolares = resumen.stream().filter(s -> "DOLARES".equals(s.moneda()))
                .anyMatch(s -> s.ventasVigentes().signum() != 0 || s.compras().signum() != 0);
        return resumen.stream().map(s -> {
            boolean soles = "SOLES".equals(s.moneda());
            var ingresos = s.ventasVigentes().subtract(s.igvVentasVigentes()).setScale(2, RoundingMode.HALF_UP);
            var diferencia = s.igvVentasVigentes().subtract(s.igvComprasRegistradas());
            var igv = diferencia.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            var favor = diferencia.negate().max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            var rentaExacta = soles ? ingresos.max(BigDecimal.ZERO).multiply(porcentaje).movePointLeft(2) : null;
            var renta = soles ? rentaExacta.setScale(0, RoundingMode.HALF_UP).setScale(2) : null;
            return new Cuadro(s.moneda(), s.ventasVigentes(), s.compras(),
                    s.ventasVigentes().subtract(s.compras()), ingresos, s.igvVentasVigentes(),
                    s.igvComprasRegistradas(), diferencia, igv, favor, soles ? porcentaje : null,
                    rentaExacta, renta, soles ? igv.add(renta) : null, soles && hayDolares);
        }).toList();
    }
}
