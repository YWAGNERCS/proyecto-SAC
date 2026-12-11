package com.bomerp.reportes.mensual;

import com.bomerp.config.exportacion.ExcelBuilder;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

/** Panel de consulta y plantilla independiente de trabajo manual. Nunca importa cambios al sistema. */
final class PanelMensualExcel {
    static final int INICIO=18, FIN_MANUAL=217;
    private XSSFWorkbook libro;
    private CellStyle texto,numero,fecha,encabezado,seccion,resultado,entradaTexto,entradaNumero,entradaFecha,porcentaje,entradaPorcentaje,titulo,nota,totalImpuestos,totalTabla,consulta;

    void agregar(ExcelBuilder excel,CierreMensualService.Reporte reporte,boolean seleccion) {
        var principal=excel.hojaLibre("Resumen mensual"); preparar(principal.getWorkbook());
        panel(principal,reporte,"SOLES",seleccion);
    }
    void agregarPlantilla(ExcelBuilder excel,CierreMensualService.Reporte reporte) {
        manual(excel.hojaLibre("Plantilla manual"),reporte);
    }
    private void preparar(XSSFWorkbook wb) {
        libro=wb;
        var calculo=wb.getCTWorkbook().isSetCalcPr()?wb.getCTWorkbook().getCalcPr():wb.getCTWorkbook().addNewCalcPr();
        calculo.setCalcMode(org.openxmlformats.schemas.spreadsheetml.x2006.main.STCalcMode.AUTO_NO_TABLE);
        calculo.setIterate(true);calculo.setIterateCount(100);calculo.setIterateDelta(.001);
        texto=estilo("253342",null,false,null,false);
        numero=estilo("253342",null,false,"#,##0.00",false);numero.setAlignment(HorizontalAlignment.RIGHT);
        fecha=estilo("253342",null,false,"dd/mm/yyyy",false);
        encabezado=estilo("173B56","E9EFF4",true,null,false);encabezado.setAlignment(HorizontalAlignment.CENTER);
        seccion=estilo("FFFFFF","244D69",true,null,false);
        resultado=estilo("173B56","E5EEF5",true,"#,##0.00",false);resultado.setAlignment(HorizontalAlignment.RIGHT);
        totalImpuestos=estilo("172B3A","FFFF00",true,"#,##0.00",false);totalImpuestos.setAlignment(HorizontalAlignment.RIGHT);
        totalTabla=estilo("215C4B","B7DFC5",true,"#,##0.00",false);totalTabla.setAlignment(HorizontalAlignment.RIGHT);
        consulta=estilo("253342","D3DAE2",false,null,false);
        entradaTexto=estilo("173B56","FFE29A",false,null,true);
        entradaNumero=estilo("173B56","FFE29A",false,"#,##0.00",true);entradaNumero.setAlignment(HorizontalAlignment.RIGHT);
        entradaFecha=estilo("173B56","FFE29A",false,"dd/mm/yyyy",true);
        porcentaje=estilo("253342",null,false,"0.00%",false);
        entradaPorcentaje=estilo("173B56","FFE29A",false,"0.00%",true);
        titulo=estilo("173B56",null,true,null,false);var f=libro.createFont();f.setFontName("Arial");f.setFontHeightInPoints((short)17);f.setBold(true);titulo.setFont(f);
        nota=estilo("566574",null,false,null,false);
    }
    private XSSFCellStyle estilo(String color,String fondo,boolean bold,String formato,boolean editable) {
        var s=libro.createCellStyle();var f=libro.createFont();f.setFontName("Arial");f.setFontHeightInPoints((short)10);f.setBold(bold);
        f.setColor(new XSSFColor(java.util.HexFormat.of().parseHex(color),new DefaultIndexedColorMap()));s.setFont(f);
        s.setVerticalAlignment(VerticalAlignment.CENTER);s.setWrapText(true);s.setLocked(!editable);
        if(fondo!=null) {s.setFillForegroundColor(new XSSFColor(java.util.HexFormat.of().parseHex(fondo),new DefaultIndexedColorMap()));s.setFillPattern(FillPatternType.SOLID_FOREGROUND);}
        if(formato!=null)s.setDataFormat(libro.createDataFormat().getFormat(formato));
        return s;
    }
    private void celda(Sheet s,int r,int c,Object valor,CellStyle estilo) {
        Row fila=s.getRow(r);if(fila==null)fila=s.createRow(r);Cell x=fila.createCell(c);x.setCellStyle(estilo);
        if(valor instanceof ExcelBuilder.Formula f)x.setCellFormula(f.expresion());
        else if(valor instanceof Number n)x.setCellValue(n.doubleValue());
        else if(valor instanceof LocalDate d)x.setCellValue(d);
        else if(valor!=null)x.setCellValue(valor.toString());
    }
    private void bloque(Sheet s,int r,int inicio,int fin,String valor,CellStyle estilo) {
        for(int c=inicio;c<=fin;c++)celda(s,r,c,c==inicio?valor:null,estilo);
        if(fin>inicio)s.addMergedRegion(new CellRangeAddress(r,r,inicio,fin));
    }
    private void base(XSSFSheet s,String nombre,String periodo,String alcance) {
        s.setDisplayGridlines(false);s.setDefaultRowHeightInPoints(22);s.setZoom(80);
        double[] anchos={12,16,23,25,8,13,13,14,3,12,16,23,25,8,13,13,14};
        for(int i=0;i<anchos.length;i++)s.setColumnWidth(i,(int)(anchos[i]*256));
        s.createRow(0).setHeightInPoints(19);s.createRow(1).setHeightInPoints(15);s.createRow(2).setHeightInPoints(7);
        if(!libro.getAllPictures().isEmpty()) {
            var a=libro.getCreationHelper().createClientAnchor();a.setCol1(0);a.setRow1(0);a.setCol2(1);a.setDx2(org.apache.poi.util.Units.pixelToEMU(70));a.setRow2(2);a.setAnchorType(ClientAnchor.AnchorType.MOVE_DONT_RESIZE);
            s.createDrawingPatriarch().createPicture(a,0);
        }
        bloque(s,3,0,16,nombre,titulo);s.getRow(3).setHeightInPoints(28);
        bloque(s,4,0,16,"Periodo: "+periodo+" · JD Refrigeración",nota);
        bloque(s,5,0,16,alcance,nota);s.getRow(5).setHeightInPoints(27);
        bloque(s,7,0,7,"Resumen comercial",seccion);bloque(s,7,9,16,"Estimación de IGV y renta · PEN",seccion);
        s.getPrintSetup().setLandscape(true);s.getPrintSetup().setPaperSize(PrintSetup.A3_PAPERSIZE);
        s.getPrintSetup().setFitWidth((short)1);s.getPrintSetup().setFitHeight((short)0);s.setFitToPage(true);
        s.setMargin(Sheet.LeftMargin,.25);s.setMargin(Sheet.RightMargin,.25);
        s.getFooter().setLeft("JD Refrigeración · "+nombre);s.getFooter().setRight("Página &P de &N");
    }
    private ExcelBuilder.Formula formula(String s) {return ExcelBuilder.formula(s);}
    private void indicador(Sheet s,int r,int c,String nombre,Object valor,boolean destacado) {
        bloque(s,r,c,c+5,nombre,destacado?resultado:texto);
        celda(s,r,c+6,valor,destacado?resultado:numero);celda(s,r,c+7,null,destacado?resultado:numero);
        s.addMergedRegion(new CellRangeAddress(r,r,c+6,c+7));
    }
    private void resumen(Sheet s,int fin,boolean usd) {
        int ultima=fin+1;
        indicador(s,8,0,"Ventas",formula("ROUND(SUM(Q19:Q"+ultima+"),2)"),false);
        indicador(s,9,0,"Compras",formula("ROUND(SUM(H19:H"+ultima+"),2)"),false);
        indicador(s,10,0,"Diferencia",formula("ROUND(G9-G10,2)"),true);
        bloque(s,11,0,7,"Ventas y compras incluyen IGV. La diferencia no es la utilidad.",nota);
        if(usd) {
            s.getRow(7).getCell(9).setCellValue("Operaciones en dólares");
            bloque(s,8,9,16,"Los dólares no se suman directamente a soles.",nota);
            bloque(s,9,9,16,"La estimación fiscal requiere conversión por documento a PEN.",nota);return;
        }
        indicador(s,8,9,"IGV a pagar",formula("MAX(ROUND(SUM(P19:P"+ultima+")-SUM(G19:G"+ultima+"),2),0)"),false);
        indicador(s,9,9,"Ingresos netos",formula("ROUND(SUM(O19:O"+ultima+"),2)"),false);
        indicador(s,10,9,"Tasa RMT",formula("G13"),false);s.getRow(10).getCell(15).setCellStyle(porcentaje);
        indicador(s,11,9,"Renta a pagar (estimada)",formula("ROUND(MAX(P10,0)*G13,0)"),false);
        indicador(s,12,9,"Total estimado de impuestos",formula("ROUND(P9+P12,2)"),true);
        for(int c=9;c<=16;c++)s.getRow(12).getCell(c,Row.MissingCellPolicy.CREATE_NULL_AS_BLANK).setCellStyle(totalImpuestos);
        s.getRow(12).setHeightInPoints(28);
        bloque(s,13,9,16,"Importes en soles. Ingresos netos: ventas sin IGV.",nota);
    }
    private int secundarios(Sheet s,int fila,int fin,boolean usd) {
        int ultima=fin+1;
        bloque(s,fila++,0,16,"Indicadores adicionales",seccion);
        indicador(s,fila,0,"Diferencia / ventas (no es utilidad)",formula("IF(G9=0,0,G11/G9)"),false);
        s.getRow(fila).getCell(6).setCellStyle(porcentaje);
        if(!usd) {
            indicador(s,fila++,9,"IGV de ventas",formula("ROUND(SUM(P19:P"+ultima+"),2)"),false);
            indicador(s,fila,0,"IGV de compras registrado",formula("ROUND(SUM(G19:G"+ultima+"),2)"),false);
            indicador(s,fila++,9,"Saldo de IGV a favor referencial",formula("MAX(ROUND(SUM(G19:G"+ultima+")-SUM(P19:P"+ultima+"),2),0)"),false);
        } else fila++;
        return fila;
    }
    private int leyenda(Sheet s,int fila) {
        var tituloLeyenda=estilo("FFFFFF","244D69",true,null,false);
        var fuenteTitulo=libro.createFont();fuenteTitulo.setFontName("Arial");fuenteTitulo.setFontHeightInPoints((short)13);fuenteTitulo.setBold(true);fuenteTitulo.setColor(IndexedColors.WHITE.getIndex());tituloLeyenda.setFont(fuenteTitulo);
        bloque(s,fila,0,16,"Leyenda de colores",tituloLeyenda);s.getRow(fila++).setHeightInPoints(34);
        String[] fondos={"244D69","B7DFC5","FFFF00","FFE29A","D3DAE2"};
        String[] nombres={"Azul","Verde suave","Amarillo intenso","Amarillo claro","Gris"};
        String[] usos={"Encabezados y secciones.","Totales de compras y ventas.","Total estimado de impuestos.",
            "Celdas editables: tasa RMT en Resumen mensual y entradas de Plantilla manual.","Información de consulta y aclaraciones."};
        for(int i=0;i<nombres.length;i++) {
            // La leyenda es de consulta: ninguna de sus celdas es editable.
            for(int parte=0;parte<2;parte++) {
                var muestra=estilo(i==0?"FFFFFF":"172B3A",fondos[i],parte==0,null,false);
                var fuente=libro.createFont();fuente.setFontName("Arial");fuente.setFontHeightInPoints((short)(parte==0?13:12));
                fuente.setBold(parte==0);fuente.setColor(new XSSFColor(java.util.HexFormat.of().parseHex(i==0?"FFFFFF":"172B3A"),new DefaultIndexedColorMap()));muestra.setFont(fuente);
                muestra.setAlignment(HorizontalAlignment.LEFT);muestra.setIndention((short)1);
                muestra.setBorderBottom(BorderStyle.MEDIUM);muestra.setBottomBorderColor(IndexedColors.WHITE.getIndex());
                bloque(s,fila,parte==0?0:2,parte==0?1:16,parte==0?nombres[i]:usos[i],muestra);
            }
            s.getRow(fila++).setHeightInPoints(38);
        }
        return fila-1;
    }
    private void cabeceras(Sheet s,boolean manual) {
        bloque(s,16,0,7,manual?"Compras / gastos manuales":"Compras exportadas",seccion);
        bloque(s,16,9,16,manual?"Ventas manuales":"Ventas vigentes exportadas",seccion);
        String[] titulos=manual?new String[]{"Fecha","Producto / servicio","Categoría","Cantidad","P. unitario sin IGV","Base","IGV","Total"}
                :new String[]{"Fecha","Documento","Cliente / proveedor","Producto / servicio","Cant.","Base","IGV","Total"};
        for(int inicio:new int[]{0,9}) for(int c=0;c<8;c++)celda(s,17,inicio+c,titulos[c],encabezado);
        s.getRow(17).setHeightInPoints(manual?44:32);
    }
    private record LineaExportada(CierreMensualService.Fila movimiento,CierreMensualService.Linea linea) {}
    private List<LineaExportada> lineas(CierreMensualService.Reporte r,String moneda,String tipo) {
        List<LineaExportada> resultado=new ArrayList<>();
        for(var f:r.movimientos()) if(f.tipo().equals(tipo)&&f.moneda().equals(moneda)&&f.incluido()) {
            if(f.detalles().isEmpty())resultado.add(new LineaExportada(f,new CierreMensualService.Linea(f.clave(),"Sin detalle disponible","",0,f.base(),f.igv(),f.total())));
            else for(var d:f.detalles())resultado.add(new LineaExportada(f,d));
        }
        return resultado;
    }
    private void panel(XSSFSheet s,CierreMensualService.Reporte r,String moneda,boolean seleccion) {
        base(s,(seleccion?"Resumen de la selección · ":"Resumen mensual · ")+(moneda.equals("SOLES")?"PEN":"USD"),r.periodo(),
                (seleccion?"SELECCIÓN PERSONALIZADA. ":"")+"Tasa RMT amarilla editable: escriba 1 % o 1,5 %. Recalcula este archivo; no cambia la tasa del sistema.");
        var compras=lineas(r,moneda,"COMPRA");var ventas=lineas(r,moneda,"VENTA");
        int fin=INICIO+Math.max(6,Math.max(compras.size(),ventas.size()))-1;
        indicador(s,12,0,"Tasa RMT aplicada",r.tasaRentaPorcentaje().movePointLeft(2),false);
        s.getRow(12).getCell(6).setCellStyle(porcentaje);
        resumen(s,fin,moneda.equals("DOLARES"));cabeceras(s,false);
        celda(s,10,15,r.tasaRentaPorcentaje().movePointLeft(2),entradaPorcentaje);
        s.getRow(10).getCell(16,Row.MissingCellPolicy.CREATE_NULL_AS_BLANK).setCellStyle(entradaPorcentaje);
        s.getRow(12).getCell(6).setCellFormula("IF(P11=\"\",\"\",P11)");
        s.getRow(11).getCell(15).setCellFormula("IF(P11=\"\",\"\",ROUND(MAX(P10,0)*G13,0))");
        s.getRow(12).getCell(15).setCellFormula("IF(P11=\"\",\"\",ROUND(P9+P12,2))");
        var validacion=s.getDataValidationHelper().createValidation(
            s.getDataValidationHelper().createDecimalConstraint(DataValidationConstraint.OperatorType.BETWEEN,"0","1"),
            new CellRangeAddressList(10,10,15,15));
        validacion.setEmptyCellAllowed(false);validacion.setShowErrorBox(true);validacion.setErrorStyle(DataValidation.ErrorStyle.STOP);
        validacion.createErrorBox("Revise la tasa","Escriba un porcentaje entre 0 % y 100 %, por ejemplo 1 % o 1,5 %.");
        s.addValidationData(validacion);
        if(r.cuadros().stream().anyMatch(CuadrosMensuales.Cuadro::estimacionParcial))
            bloque(s,15,0,16,"Estimado parcial: existen dólares sin consolidar. El cuadro fiscal usa documentos válidos en producción y no presenta declaraciones.",nota);
        else bloque(s,15,0,16,"Resumen comercial operativo. Estimación fiscal: documentos válidos en producción, crédito validado y saldos revisados. No presenta declaraciones.",nota);
        for(int inicio:new int[]{0,9}) {
            var datos=inicio==0?compras:ventas;
            for(int i=0;i<datos.size();i++) {
                var f=datos.get(i).movimiento();var d=datos.get(i).linea();int fila=INICIO+i;
                celda(s,fila,inicio,f.fecha(),fecha);celda(s,fila,inicio+1,f.numero(),texto);celda(s,fila,inicio+2,f.tercero(),texto);
                celda(s,fila,inicio+3,d.descripcion(),texto);celda(s,fila,inicio+4,d.cantidad(),numero);
                celda(s,fila,inicio+5,d.base(),numero);celda(s,fila,inicio+6,d.igv(),numero);celda(s,fila,inicio+7,d.total(),numero);
                s.getRow(fila).setHeightInPoints(Math.max(s.getRow(fila).getHeightInPoints(),14*(float)Math.ceil((double)Math.max(d.descripcion()==null?0:d.descripcion().length(),f.tercero()==null?0:f.tercero().length())/25)+8));
            }
        }
        totales(s,fin);
        int ultima=secundarios(s,fin+3,fin,moneda.equals("DOLARES"))+1;
        bloque(s,ultima++,0,16,"Documentos aceptados en producción · "+(moneda.equals("SOLES")?"PEN":"USD"),seccion);
        var conciliacion=r.resumen().stream().filter(x->x.moneda().equals(moneda)).findFirst();
        if(conciliacion.isPresent()) {
            var x=conciliacion.get();
            indicador(s,ultima++,0,"Comprobantes originales",x.documentosValidos(),false);
            indicador(s,ultima-1,9,"Notas de crédito (descuento)",x.notasValidas(),false);
            indicador(s,ultima++,0,"Débito fiscal",x.igvDocumentosNeto(),false);
            indicador(s,ultima-1,9,"IGV documental menos IGV de compras",x.diferenciaIgvReferencial(),false);
        }
        bloque(s,++ultima,0,16,"Este bloque es independiente del resumen operativo. Los documentos BETA y SIMULADO no se incluyen aquí. No sume ventas y comprobantes de una misma operación.",nota);
        s.getRow(ultima++).setHeightInPoints(32);
        if(r.fiscal()!=null) ultima=fiscal(s,ultima+1,r,seleccion);
        if(!seleccion && r.cobranza()!=null) {
            bloque(s,++ultima,0,16,"Cobranza de las ventas del periodo · estado actual",seccion);
            bloque(s,++ultima,0,16,"Incluye cobros posteriores al mes consultado. Las constancias no son dinero recibido directamente por JD. Los pendientes continúan en Cobranza.",nota);
            s.getRow(ultima).setHeightInPoints(34);
            for(var cobro:r.cobranza().totales()) {
                bloque(s,++ultima,0,16,cobro.moneda(),encabezado);
                indicador(s,++ultima,0,"Ventas vigentes con IGV",cobro.ventas(),false);
                indicador(s,ultima,9,"Constancias acreditadas",cobro.constancias(),false);
                indicador(s,++ultima,0,"Recibido directamente por JD",cobro.recibidoJD()==null?"Sin desglose":cobro.recibidoJD(),false);
                indicador(s,ultima,9,"Pendiente de pago a JD",cobro.pendienteJD(),true);
                indicador(s,++ultima,0,"Constancias pendientes de acreditar",cobro.constanciasPendientes(),false);
                indicador(s,ultima,9,"Saldo total pendiente",cobro.saldoPendiente(),true);
                if(cobro.reembolsosPendientes().signum()>0)indicador(s,++ultima,0,"Pendiente de devolver al cliente",cobro.reembolsosPendientes(),true);
                if(cobro.reembolsosRealizados().signum()>0)indicador(s,++ultima,0,"Dinero ya reembolsado",cobro.reembolsosRealizados(),false);
            }
        }
        bloque(s,++ultima,0,16,"Criterios del cierre",seccion);
        for(String observacion:r.observaciones()) {
            bloque(s,++ultima,0,16,observacion,nota);
            s.getRow(ultima).setHeightInPoints(32);
        }
        bloque(s,++ultima,0,16,"Pendiente de revisión contable: compras con derecho a crédito fiscal, periodo de las notas de crédito y saldos anteriores. El total es una estimación.",consulta);
        s.getRow(ultima).setHeightInPoints(32);
        ultima=leyenda(s,ultima+2);
        s.setTabColor(new XSSFColor(java.util.HexFormat.of().parseHex("285F86"),new DefaultIndexedColorMap()));
        s.protectSheet("");libro.setPrintArea(libro.getSheetIndex(s),0,16,0,ultima);
    }
    private int fiscal(Sheet s,int fila,CierreMensualService.Reporte r,boolean seleccion) {
        bloque(s,fila++,0,16,"Revisión fiscal guardada (PEN)",seccion);
        var f=r.fiscal().totales().stream().filter(x->x.moneda().equals("SOLES")).findFirst().orElseThrow();
        int inicio=fila;
        String[] nombres={"Ingresos netos documentales","Débito fiscal","Crédito fiscal","IGV de compras por revisar",
            "IGV de compras no aplicable","Saldo anterior de IGV","Saldo anterior de renta","IGV a pagar","Renta antes del saldo anterior","Renta a pagar estimada","Saldo de IGV para revisar el siguiente mes","Saldo de renta para revisar el siguiente mes","Total estimado de impuestos"};
        Object[] valores={f.ingresosNetos(),f.igvVentas(),f.creditoValidado(),f.igvPendiente(),f.igvNoAplicable(),f.saldoIgvAnterior(),f.saldoRentaAnterior(),
            formula("MAX(G"+(inicio+2)+"-G"+(inicio+3)+"-G"+(inicio+6)+",0)"),
            formula("IF(P11=\"\",\"\",ROUND(MAX(G"+(inicio+1)+",0)*G13,0))"),
            formula("IF(P11=\"\",\"\",MAX(G"+(inicio+9)+"-G"+(inicio+7)+",0))"),
            formula("MAX(G"+(inicio+3)+"+G"+(inicio+6)+"-G"+(inicio+2)+",0)"),
            formula("IF(P11=\"\",\"\",MAX(G"+(inicio+7)+"-G"+(inicio+9)+",0))"),
            formula("IF(P11=\"\",\"\",SUM(G"+(inicio+8)+",G"+(inicio+10)+"))")};
        for(int i=0;i<nombres.length;i++) indicador(s,fila++,0,nombres[i],valores[i],i==12);
        // Los cuadros conservan su ubicación y formato; apuntan al cálculo fiscal de este bloque.
        s.getRow(8).getCell(15).setCellFormula("G"+(inicio+8));
        s.getRow(9).getCell(15).setCellFormula("G"+(inicio+1));
        s.getRow(11).getCell(15).setCellFormula("G"+(inicio+10));
        s.getRow(12).getCell(15).setCellFormula("G"+(inicio+13));
        s.getRow(13).getCell(9).setCellValue("Documentos válidos en producción. Crédito fiscal y saldos revisados; detalle abajo.");
        bloque(s,fila++,0,16,seleccion?"Selección personalizada: sin aplicar los saldos anteriores del mes.":"Sustento de saldos anteriores: "+r.fiscal().saldoAnterior().sustento(),nota);
        s.getRow(fila-1).setHeightInPoints(34);
        bloque(s,fila++,0,16,"Periodo, crédito fiscal y sustento de compras y notas",seccion);
        bloque(s,fila,0,3,"Documento",encabezado);
        bloque(s,fila,4,7,"Periodo / estado del crédito",encabezado);
        bloque(s,fila,9,14,"Sustento",encabezado);
        bloque(s,fila++,15,16,"Crédito de compra completa (moneda original)",encabezado);
        s.getRow(fila-1).setHeightInPoints(40);
        for(var mov:r.movimientos()) {
            var d=r.fiscal().documentos().get(mov.clave());if(d==null)continue;
            bloque(s,fila,0,3,mov.tipo()+" "+mov.numero(),texto);
            bloque(s,fila,4,7,"Periodo: "+d.periodo()+" / "+d.estado(),texto);
            bloque(s,fila,9,14,d.sustento(),nota);
            celda(s,fila++,15,d.credito(),numero);s.getRow(fila-1).setHeightInPoints(40);
        }
        if(r.fiscal().totales().stream().anyMatch(x->x.moneda().equals("DOLARES")&&(x.igvVentas().signum()!=0||x.creditoValidado().signum()!=0))) {
            bloque(s,fila++,0,16,"USD: consulte los documentos en Operaciones. No se suman a PEN sin conversión fiscal por documento.",nota);
        }
        return fila;
    }
    private void totales(Sheet s,int fin) {
        int fila=fin+1;
        for(int inicio:new int[]{0,9}) {
            bloque(s,fila,inicio,inicio+4,inicio==0?"TOTAL COMPRAS":"TOTAL VENTAS VIGENTES",totalTabla);
            for(int c=inicio+5;c<=inicio+7;c++) {
                String columna=org.apache.poi.ss.util.CellReference.convertNumToColString(c);
                celda(s,fila,c,formula("ROUND(SUM("+columna+"19:"+columna+(fin+1)+"),2)"),totalTabla);
            }
        }
        s.getRow(fila).setHeightInPoints(28);
    }
    private void manual(XSSFSheet s,CierreMensualService.Reporte r) {
        base(s,"Hoja de trabajo manual · PEN",r.periodo(),"Plantilla independiente: celdas amarillas editables. Hasta 200 filas por tabla. No modifica SGE-JD ni el cierre exportado.");
        for(int i=s.getNumMergedRegions()-1;i>=0;i--) if(s.getMergedRegion(i).getFirstRow()==4) s.removeMergedRegion(i);
        bloque(s,4,0,1,"Mes de trabajo",texto);celda(s,4,2,YearMonth.parse(r.periodo()).atDay(1),entradaFecha);
        bloque(s,12,0,1,"IGV de la plantilla",texto);celda(s,12,2,new BigDecimal("0.18"),entradaPorcentaje);
        bloque(s,12,4,5,"Tasa RMT",texto);celda(s,12,6,r.tasaRentaPorcentaje().movePointLeft(2),entradaPorcentaje);
        resumen(s,FIN_MANUAL,false);cabeceras(s,true);
        bloque(s,15,0,16,"Importes en soles. Ingrese precios SIN IGV; las fórmulas calculan base, IGV y total. Los cambios son locales a este archivo; estimación sin efecto tributario.",nota);
        var ayuda=s.getDataValidationHelper();
        for(int inicio:new int[]{0,9}) {
            for(int fila=INICIO;fila<=FIN_MANUAL;fila++) {
                int x=fila+1;String a=org.apache.poi.ss.util.CellReference.convertNumToColString(inicio),b=org.apache.poi.ss.util.CellReference.convertNumToColString(inicio+1),
                    d=org.apache.poi.ss.util.CellReference.convertNumToColString(inicio+3),e=org.apache.poi.ss.util.CellReference.convertNumToColString(inicio+4),
                    f=org.apache.poi.ss.util.CellReference.convertNumToColString(inicio+5),g=org.apache.poi.ss.util.CellReference.convertNumToColString(inicio+6);
                for(int c=0;c<5;c++)celda(s,fila,inicio+c,null,c==0?entradaFecha:c>=3?entradaNumero:entradaTexto);
                celda(s,fila,inicio+5,formula("IF(OR("+a+x+"=\"\","+b+x+"=\"\","+d+x+"=\"\","+e+x+"=\"\"),\"\",ROUND("+d+x+"*"+e+x+",2))"),numero);
                celda(s,fila,inicio+6,formula("IF("+f+x+"=\"\",\"\",ROUND("+f+x+"*$C$13,2))"),numero);
                celda(s,fila,inicio+7,formula("IF("+f+x+"=\"\",\"\",ROUND("+f+x+"+"+g+x+",2))"),numero);
            }
            validar(s,ayuda.createExplicitListConstraint(new String[]{"Equipo","Material","Servicio","Mano de obra","Otros"}),INICIO,FIN_MANUAL,inicio+2,inicio+2,"Elija una categoría de la lista.");
            validar(s,ayuda.createDateConstraint(DataValidationConstraint.OperatorType.BETWEEN,"DATE(YEAR($C$5),MONTH($C$5),1)","EOMONTH($C$5,0)","dd/mm/yyyy"),INICIO,FIN_MANUAL,inicio,inicio,"Use una fecha del mes de trabajo.");
            validar(s,ayuda.createIntegerConstraint(DataValidationConstraint.OperatorType.BETWEEN,"1","1000000"),INICIO,FIN_MANUAL,inicio+3,inicio+3,"La cantidad debe ser un entero positivo.");
            validar(s,ayuda.createDecimalConstraint(DataValidationConstraint.OperatorType.BETWEEN,"0","1000000000"),INICIO,FIN_MANUAL,inicio+4,inicio+4,"Ingrese un precio sin IGV mayor o igual a cero.");
        }
        for(int col:new int[]{2,6})validar(s,ayuda.createDecimalConstraint(DataValidationConstraint.OperatorType.BETWEEN,"0","1"),12,12,col,col,"Use un porcentaje entre 0 % y 100 %.");
        totales(s,FIN_MANUAL);
        int ultima=secundarios(s,FIN_MANUAL+3,FIN_MANUAL,false);
        ultima=leyenda(s,ultima+2);
        s.protectSheet("");libro.setPrintArea(libro.getSheetIndex(s),0,16,0,ultima);
    }
    private void validar(XSSFSheet s,DataValidationConstraint regla,int r1,int r2,int c1,int c2,String mensaje) {
        var v=s.getDataValidationHelper().createValidation(regla,new CellRangeAddressList(r1,r2,c1,c2));
        v.setEmptyCellAllowed(true);v.setShowErrorBox(true);v.setErrorStyle(DataValidation.ErrorStyle.STOP);v.createErrorBox("Revise el dato",mensaje);
        v.setShowPromptBox(true);v.createPromptBox("Dato de trabajo manual",mensaje);s.addValidationData(v);
    }
}
