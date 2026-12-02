package com.bomerp.reportes;

import com.bomerp.reportes.mensual.*;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

class CuadrosMensualesTest {
    private CierreMensualService.Resumen resumen(String moneda,String ventas,String compras,String igvVentas,String igvCompras) {
        var v=new BigDecimal(ventas);var c=new BigDecimal(compras);var iv=new BigDecimal(igvVentas);var ic=new BigDecimal(igvCompras);
        return new CierreMensualService.Resumen(moneda,v,c,iv,ic,BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO,ic.negate(),iv.subtract(ic));
    }
    @Test void reproduceLosDosCuadrosConComprasReconciliadas() {
        var c=CuadrosMensuales.calcular(List.of(resumen("SOLES","19072.58","8344.36","2909.38","1272.87")),BigDecimal.ONE).getFirst();
        assertThat(c.diferenciaComercial()).isEqualByComparingTo("10728.22");
        assertThat(c.ingresosNetos()).isEqualByComparingTo("16163.20");
        assertThat(c.diferenciaIgv()).isEqualByComparingTo("1636.51");
        assertThat(c.rentaSinRedondear()).isEqualByComparingTo("161.632");
        assertThat(c.rentaEstimada()).isEqualByComparingTo("162");
        assertThat(c.totalEstimado()).isEqualByComparingTo("1798.51");
        assertThat(c.estimacionParcial()).isFalse();
    }
    @Test void saldoIgvAFavorNoReduceLaRentaNiGeneraPagoNegativo() {
        var c=CuadrosMensuales.calcular(List.of(resumen("SOLES","1180","2360","180","360")),BigDecimal.ONE).getFirst();
        assertThat(c.diferenciaIgv()).isEqualByComparingTo("-180");
        assertThat(c.igvEstimadoAPagar()).isZero();assertThat(c.saldoIgvFavor()).isEqualByComparingTo("180");
        assertThat(c.rentaEstimada()).isEqualByComparingTo("10");assertThat(c.totalEstimado()).isEqualByComparingTo("10");
    }
    @Test void noDeclaraRentaEnDolaresYAdvierteQueSolesEsParcial() {
        var cuadros=CuadrosMensuales.calcular(List.of(resumen("SOLES","118","0","18","0"),
                resumen("DOLARES","1180","0","180","0")),new BigDecimal("1.5"));
        assertThat(cuadros.getFirst().rentaEstimada()).isEqualByComparingTo("2");
        assertThat(cuadros.getFirst().estimacionParcial()).isTrue();
        var usd=cuadros.getLast();assertThat(usd.rentaEstimada()).isNull();assertThat(usd.totalEstimado()).isNull();
        assertThat(usd.tasaRentaPorcentaje()).isNull();
    }
    @Test void redondeaLaRentaComoElModeloYSinRentaNegativa() {
        var mitad=CuadrosMensuales.calcular(List.of(resumen("SOLES","59","0","9","0")),BigDecimal.ONE).getFirst();
        assertThat(mitad.rentaEstimada()).isEqualByComparingTo("1");
        var debajo=CuadrosMensuales.calcular(List.of(resumen("SOLES","57.82","0","8.82","0")),BigDecimal.ONE).getFirst();
        assertThat(debajo.rentaEstimada()).isZero();
        var negativa=CuadrosMensuales.calcular(List.of(resumen("SOLES","-118","0","-18","0")),BigDecimal.ONE).getFirst();
        assertThat(negativa.ingresosNetos()).isEqualByComparingTo("-100");assertThat(negativa.rentaEstimada()).isZero();
    }
    @Test void validaTasaSinSustituirCeroPorUno() {
        assertThat(CuadrosMensuales.validarTasa(null)).isEqualByComparingTo("1");
        assertThat(CuadrosMensuales.validarTasa(BigDecimal.ZERO)).isZero();
        assertThat(CuadrosMensuales.validarTasa(new BigDecimal("1.2345"))).isEqualByComparingTo("1.2345");
        for(String tasa:List.of("-1","100.01","1.00001"))
            assertThatThrownBy(()->CuadrosMensuales.validarTasa(new BigDecimal(tasa))).isInstanceOf(IllegalArgumentException.class);
    }
}
