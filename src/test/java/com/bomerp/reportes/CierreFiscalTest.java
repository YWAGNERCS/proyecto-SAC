package com.bomerp.reportes;

import com.bomerp.reportes.mensual.*;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CierreFiscalTest {
    private BigDecimal n(String v){return new BigDecimal(v);}
    private CierreMensualService.Fila fila(String tipo,long id,String base,String igv,boolean incluida){
        return new CierreMensualService.Fila(tipo,id,LocalDate.of(2026,11,1),tipo+id,"Ejemplo","SOLES","ACEPTADO","PRODUCCION",n(base),n(igv),n(base).add(n(igv)),incluida);
    }
    private RevisionMensualService.Saldo saldo(String igv,String renta){return new RevisionMensualService.Saldo("2026-11",n(igv),n(renta),"Saldo conciliado", "lucy",0L);}
    private Map<String,CierreFiscal.Documento> revision(String estado,String credito){return Map.of("COMPRA:1",new CierreFiscal.Documento("2026-11",estado,n(credito),n("90"),"Revisado"));}
    @Test void originalesMenosNotasSinSumarVentaOperativaNiPruebas(){
        var filas=List.of(fila("COMPROBANTE",1,"1000","180",true),fila("VENTA",1,"900","162",true),fila("NOTA_CREDITO",1,"-100","-18",true),fila("COMPROBANTE",2,"5000","900",false));
        var t=CierreFiscal.calcular(filas,Map.of(),saldo("0","0"),n("1")).totales().getFirst();
        assertThat(t.ingresosNetos()).isEqualByComparingTo("900");assertThat(t.igvAPagar()).isEqualByComparingTo("162");assertThat(t.totalEstimado()).isEqualByComparingTo("171");
    }
    @Test void pendientesNoGeneranCreditoValidadoPermiteParteYSeparaSaldos(){
        var filas=List.of(fila("COMPROBANTE",1,"1000","180",true),fila("COMPRA",1,"500","90",true));
        var pendiente=CierreFiscal.calcular(filas,Map.of(),saldo("0","0"),n("1")).totales().getFirst();
        assertThat(pendiente.creditoValidado()).isZero();assertThat(pendiente.igvPendiente()).isEqualByComparingTo("90");assertThat(pendiente.comprasPendientes()).isEqualTo(1);
        var validado=CierreFiscal.calcular(filas,revision("VALIDADO","60"),saldo("150","3"),n("1")).totales().getFirst();
        assertThat(validado.igvAPagar()).isZero();assertThat(validado.saldoIgvSiguiente()).isEqualByComparingTo("30");
        assertThat(validado.igvNoAplicable()).isEqualByComparingTo("30");assertThat(validado.rentaAPagar()).isEqualByComparingTo("7");assertThat(validado.totalEstimado()).isEqualByComparingTo("7");
        var no=CierreFiscal.calcular(filas,revision("NO_APLICA","0"),saldo("0","20"),n("1")).totales().getFirst();
        assertThat(no.creditoValidado()).isZero();assertThat(no.igvNoAplicable()).isEqualByComparingTo("90");assertThat(no.saldoRentaSiguiente()).isEqualByComparingTo("10");assertThat(no.totalEstimado()).isEqualByComparingTo("180");
    }
    @Test void seleccionProrrateaCreditoYSinAplicarSaldosCompletos(){
        var d1=new CierreMensualService.Linea("COMPRA:1:1","Material A","MATERIAL",1,n("200"),n("36"),n("236"));
        var d2=new CierreMensualService.Linea("COMPRA:1:2","Material B","MATERIAL",1,n("300"),n("54"),n("354"));
        var compra=new CierreMensualService.Fila("COMPRA",1L,LocalDate.of(2026,11,1),"F001-1","Proveedor","SOLES","PAGADA",null,n("500"),n("90"),n("590"),true,List.of(d1,d2));
        var filas=List.of(compra,fila("COMPROBANTE",1,"1000","180",true));
        var f=CierreFiscal.calcular(filas,revision("VALIDADO","60"),saldo("100","5"),n("1"));
        var original=new CierreMensualService.Reporte("2026-11",List.of(),filas,List.of(),n("1"),List.of(),f);
        var servicio=new CierreMensualService(null,null,null);
        var t=servicio.seleccionar(original,List.of("COMPRA:1:1","COMPROBANTE:1")).fiscal().totales().getFirst();
        assertThat(t.creditoValidado()).isEqualByComparingTo("24");assertThat(t.saldoIgvAnterior()).isZero();assertThat(t.saldoRentaAnterior()).isZero();assertThat(t.totalEstimado()).isEqualByComparingTo("166");
    }
    @Test void exportacionConservaCuatroHojasDisenoYConcuerdaConFiscal() throws Exception {
        var filas=List.of(fila("COMPRA",1,"500","90",true),fila("COMPROBANTE",1,"1000","180",true),fila("VENTA",1,"1000","180",true));
        var fiscal=CierreFiscal.calcular(filas,revision("VALIDADO","60"),saldo("50","3"),n("1"));
        var c=new CierreMensualService.Resumen("SOLES",n("1180"),n("590"),n("180"),n("90"),n("1180"),n("0"),n("180"),n("90"),n("90"));
        var r=new CierreMensualService.Reporte("2026-11",List.of(c),filas,List.of("Ejemplo de revisión"),n("1"),CuadrosMensuales.calcular(List.of(c),n("1")),fiscal);
        var servicio=mock(CierreMensualService.class);when(servicio.obtener(2026,11,null)).thenReturn(r);
        var bytes=new CierreMensualController(servicio).exportar(2026,11).getBody();
        try(var wb=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))){
            assertThat(wb.getNumberOfSheets()).isEqualTo(4);var s=wb.getSheetAt(0);
            assertThat(s.getRow(8).getCell(15).getNumericCellValue()).isEqualTo(70);
            assertThat(s.getRow(9).getCell(15).getNumericCellValue()).isEqualTo(1000);
            assertThat(s.getRow(11).getCell(15).getNumericCellValue()).isEqualTo(7);
            assertThat(s.getRow(12).getCell(15).getNumericCellValue()).isEqualTo(77);
            assertThat(((org.apache.poi.xssf.usermodel.XSSFCellStyle)s.getRow(12).getCell(15).getCellStyle()).getFillForegroundXSSFColor().getARGBHex()).endsWith("FFFF00");
            assertThat(s.getRow(8).getCell(6).getNumericCellValue()).isEqualTo(1180);
            var tasa=s.getRow(10).getCell(15);
            assertThat(tasa.getCellStyle().getLocked()).isFalse();
            assertThat(s.getRow(12).getCell(15).getCellStyle().getLocked()).isTrue();
            var evaluador=wb.getCreationHelper().createFormulaEvaluator();
            tasa.setCellValue(.015);evaluador.clearAllCachedResultValues();evaluador.evaluateAll();
            assertThat(s.getRow(11).getCell(15).getNumericCellValue()).isEqualTo(12);
            assertThat(s.getRow(12).getCell(15).getNumericCellValue()).isEqualTo(82);
            tasa.setCellValue(0);evaluador.clearAllCachedResultValues();evaluador.evaluateAll();
            assertThat(s.getRow(11).getCell(15).getNumericCellValue()).isZero();
            assertThat(s.getRow(12).getCell(15).getNumericCellValue()).isEqualTo(70);
            tasa.setBlank();evaluador.clearAllCachedResultValues();evaluador.evaluateAll();
            assertThat(s.getRow(12).getCell(15).getStringCellValue()).isEmpty();
            assertThat(s.getRow(8).getCell(15).getNumericCellValue()).isEqualTo(70);
            tasa.setCellValue(.01);evaluador.clearAllCachedResultValues();evaluador.evaluateAll();
            assertThat(s.getRow(12).getCell(15).getNumericCellValue()).isEqualTo(77);
            java.nio.file.Files.write(java.nio.file.Path.of("target/cierre_fiscal_revisado.xlsx"),bytes);
        }
    }
}
