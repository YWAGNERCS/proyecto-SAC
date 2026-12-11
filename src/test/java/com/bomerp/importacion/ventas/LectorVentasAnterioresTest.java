package com.bomerp.importacion.ventas;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class LectorVentasAnterioresTest {
    @Test void plantillaDeCatalogoIndicaDondeDebeCargarse() throws Exception {
        try(var recurso=getClass().getResourceAsStream("/importacion/plantilla-catalogo.xlsx")) {
            assertThatThrownBy(()->LectorVentasAnteriores.excel(recurso.readAllBytes(),"cualquier-nombre.xlsx"))
                .hasMessageContaining("catálogo de productos").hasMessageContaining("Inventario > Productos > Importar desde Excel");
        }
    }
    private byte[] ejemploIso(boolean fecha1904,String fecha) throws Exception {
        try(var recurso=getClass().getResourceAsStream("/importacion/ventas-ejemplo-iso.xlsx");
            var wb=new org.apache.poi.xssf.usermodel.XSSFWorkbook(recurso);var out=new java.io.ByteArrayOutputStream()) {
            var propiedades=wb.getCTWorkbook().getWorkbookPr();
            if(propiedades==null)propiedades=wb.getCTWorkbook().addNewWorkbookPr();
            propiedades.setDate1904(fecha1904);
            wb.getSheet("1 Ventas").getRow(7).getCell(2).getCTCell().setV(fecha);
            wb.write(out);return out.toByteArray();
        }
    }
    @Test void conservaFechaIsoEnLibroConCalendario1904() throws Exception {
        var docs=LectorVentasAnteriores.excel(ejemploIso(true,"2026-11-10"),"ejemplo.xlsx");
        assertThat(docs.getFirst().fecha).isEqualTo(java.time.LocalDate.of(2026,11,10));
        assertThat(docs.getFirst().pagos.getFirst().fecha()).isEqualTo(java.time.LocalDate.of(2026,11,15));
    }
    @Test void fechaIsoInvalidaIndicaHojaYCelda() throws Exception {
        assertThatThrownBy(()->LectorVentasAnteriores.excel(ejemploIso(false,"2026-02-30"),"ejemplo.xlsx"))
            .hasMessageContaining("1 Ventas, celda C8: fecha ISO inválida");
    }
    @Test void leeExcelConFechasIsoDelEjemploEntregado() throws Exception {
        try(var recurso=getClass().getResourceAsStream("/importacion/ventas-ejemplo-iso.xlsx")) {
            var docs=LectorVentasAnteriores.excel(recurso.readAllBytes(),"ejemplo.xlsx");
            assertThat(docs).hasSize(3);
            assertThat(docs.getFirst().fecha).isEqualTo(java.time.LocalDate.of(2026,11,10));
            assertThat(docs.getFirst().vencimiento).isEqualTo(java.time.LocalDate.of(2026,12,10));
            assertThat(docs.getFirst().pagos).hasSize(2);
            assertThat(docs.getFirst().pagos.getFirst().fecha()).isEqualTo(java.time.LocalDate.of(2026,11,15));
            assertThat(docs.getFirst().cobrado).isEqualByComparingTo("1000");
            assertThat(docs.get(1).codigo).isEqualTo("022");
            assertThat(docs.get(2).moneda).isEqualTo("USD");
            assertThat(docs.get(2).cambio).isEqualByComparingTo("3.8");
            assertThat(docs).allSatisfy(d->assertThat(d.errores).isEmpty());
        }
    }
    @Test void leeEstructuraUbl21DelEmisorConCuotasYDetraccionSinInventarAceptacion() throws Exception {
        try(var recurso=getClass().getResourceAsStream("/importacion/venta-ubl21.xml")) {
            assertThat(recurso).isNotNull();
            var d=LectorVentasAnteriores.xml(recurso.readAllBytes(),"venta.xml","20521632268");
            assertThat(d.clave()).isEqualTo("F099-00001001");assertThat(d.lineas).hasSize(4);
            assertThat(d.base).isEqualByComparingTo("2244.50");assertThat(d.igv).isEqualByComparingTo("404.01");
            assertThat(d.total).isEqualByComparingTo("2648.51");assertThat(d.codigo).isEqualTo("030");
            assertThat(d.deposito).isEqualByComparingTo("106");assertThat(d.errores).isEmpty();assertThat(d.cobrado).isNull();
        }
    }
}
