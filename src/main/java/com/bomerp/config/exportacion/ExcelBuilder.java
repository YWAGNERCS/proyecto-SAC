package com.bomerp.config.exportacion;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Arma archivos Excel (.xlsx) con un formato común para todos los módulos:
 * título, subtítulo (filtros y fecha de generación), encabezados con color,
 * montos con 2 decimales, fechas dd/mm/aaaa, autofiltro y encabezado fijo.
 *
 * Uso:
 *   ExcelBuilder excel = new ExcelBuilder();
 *   excel.hoja("Ventas", "Reporte de ventas", "Del 01/10 al 13/10",
 *           ExcelBuilder.texto("Cliente"), ExcelBuilder.moneda("Total"))
 *        .fila("SPSA", new BigDecimal("1200.50"));
 *   return ExcelBuilder.descargar(excel.generar(), "ventas.xlsx");
 */
public class ExcelBuilder {

    public enum Tipo { TEXTO, ENTERO, MONEDA, FECHA, TIPO_CAMBIO }

    /** Fórmula interna del reporte; el contenido del usuario siempre se exporta como texto. */
    public record Formula(String expresion) {}
    public static Formula formula(String expresion) { return new Formula(expresion); }
    public void recalcularFormulas() { libro.getCreationHelper().createFormulaEvaluator().evaluateAll(); }

    public record Columna(String titulo, Tipo tipo) {}

    public static Columna texto(String titulo) { return new Columna(titulo, Tipo.TEXTO); }
    public static Columna entero(String titulo) { return new Columna(titulo, Tipo.ENTERO); }
    public static Columna moneda(String titulo) { return new Columna(titulo, Tipo.MONEDA); }
    public static Columna fecha(String titulo) { return new Columna(titulo, Tipo.FECHA); }
    public static Columna tipoCambio(String titulo) { return new Columna(titulo, Tipo.TIPO_CAMBIO); }

    public static final int FILA_ENCABEZADO = 6;
    private static final DateTimeFormatter GENERADO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final Workbook libro = new XSSFWorkbook();
    private final List<Hoja> hojas = new ArrayList<>();
    private final CellStyle estiloTitulo;
    private final CellStyle estiloSubtitulo;
    private final CellStyle estiloEncabezado;
    private final CellStyle estiloMoneda;
    private final CellStyle estiloFecha;
    private final CellStyle estiloEntero;
    private final CellStyle estiloTipoCambio;
    private final CellStyle estiloSeccion;
    private final CellStyle[][] estilosDatos = new CellStyle[2][Tipo.values().length];
    private final CellStyle[] estilosTotales = new CellStyle[Tipo.values().length];
    private int logo = -1;

    public ExcelBuilder() {
        DataFormat formato = libro.createDataFormat();
        libro.setMissingCellPolicy(Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        Font normal=libro.getFontAt(0);
        normal.setFontName("Arial"); normal.setFontHeightInPoints((short)11);
        Font texto=fuente(11,false,"253342"), negrita=fuente(11,true,"173B56");
        estiloTitulo=libro.createCellStyle(); estiloTitulo.setFont(fuente(16,true,"173B56"));
        estiloSubtitulo=libro.createCellStyle(); estiloSubtitulo.setFont(fuente(10,false,"566574"));
        estiloSubtitulo.setWrapText(true); estiloSubtitulo.setVerticalAlignment(VerticalAlignment.CENTER);
        estiloEncabezado=libro.createCellStyle(); estiloEncabezado.setFont(negrita);
        ((XSSFCellStyle)estiloEncabezado).setFillForegroundColor(color("E9EFF4"));
        estiloEncabezado.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        estiloEncabezado.setAlignment(HorizontalAlignment.CENTER);
        estiloEncabezado.setVerticalAlignment(VerticalAlignment.CENTER);
        estiloEncabezado.setWrapText(true); estiloEncabezado.setBorderBottom(BorderStyle.THIN);
        estiloEncabezado.setBottomBorderColor(IndexedColors.GREY_40_PERCENT.getIndex());
        estiloSeccion=libro.createCellStyle(); estiloSeccion.setFont(fuente(11,true,"FFFFFF"));
        ((XSSFCellStyle)estiloSeccion).setFillForegroundColor(color("244D69"));
        estiloSeccion.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        estiloSeccion.setVerticalAlignment(VerticalAlignment.CENTER); estiloSeccion.setIndention((short)1);
        estiloMoneda=libro.createCellStyle(); estiloMoneda.setDataFormat(formato.getFormat("#,##0.00"));
        estiloFecha=libro.createCellStyle(); estiloFecha.setDataFormat(formato.getFormat("dd/mm/yyyy"));
        estiloEntero=libro.createCellStyle(); estiloEntero.setDataFormat(formato.getFormat("#,##0"));
        estiloTipoCambio=libro.createCellStyle(); estiloTipoCambio.setDataFormat(formato.getFormat("0.000"));
        for(Tipo tipo:Tipo.values()) {
            CellStyle base=switch(tipo) {
                case MONEDA -> estiloMoneda; case FECHA -> estiloFecha;
                case ENTERO -> estiloEntero; case TIPO_CAMBIO -> estiloTipoCambio;
                default -> libro.createCellStyle();
            };
            for(int banda=0;banda<2;banda++) {
                XSSFCellStyle estilo=(XSSFCellStyle)libro.createCellStyle(); estilo.cloneStyleFrom(base);
                estilo.setFont(texto); estilo.setVerticalAlignment(VerticalAlignment.CENTER);
                estilo.setAlignment(tipo==Tipo.TEXTO?HorizontalAlignment.LEFT:tipo==Tipo.FECHA?HorizontalAlignment.CENTER:HorizontalAlignment.RIGHT);
                estilo.setWrapText(tipo==Tipo.TEXTO);
                estilo.setFillForegroundColor(color(banda==0?"FFFFFF":"F7F9FB"));
                estilo.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                estilosDatos[banda][tipo.ordinal()]=estilo;
            }
            XSSFCellStyle total=(XSSFCellStyle)libro.createCellStyle();total.cloneStyleFrom(estilosDatos[0][tipo.ordinal()]);
            total.setFont(negrita);total.setFillForegroundColor(color("E5EEF5"));
            total.setBorderTop(BorderStyle.THIN);total.setTopBorderColor(IndexedColors.GREY_40_PERCENT.getIndex());
            estilosTotales[tipo.ordinal()]=total;
        }
        try(InputStream imagen=ExcelBuilder.class.getResourceAsStream("/static/images/logo.png")) {
            if(imagen!=null) logo=libro.addPicture(imagen.readAllBytes(),Workbook.PICTURE_TYPE_PNG);
        } catch(IOException e) {throw new UncheckedIOException("No se pudo leer el logo de JD",e);}
    }
    private Font fuente(int puntos,boolean negrita,String hex) {
        XSSFFont fuente=(XSSFFont)libro.createFont();fuente.setFontName("Arial");
        fuente.setFontHeightInPoints((short)puntos);fuente.setBold(negrita);fuente.setColor(color(hex));return fuente;
    }

    private static XSSFColor color(String hex) {
        return new XSSFColor(java.util.HexFormat.of().parseHex(hex), new DefaultIndexedColorMap());
    }

    /** Hoja con distribución propia, para paneles con tablas paralelas. */
    public XSSFSheet hojaLibre(String nombre) { return ((XSSFWorkbook)libro).createSheet(nombre); }

    public Hoja hoja(String nombre, String titulo, String subtitulo, Columna... columnas) {
        Hoja hoja = new Hoja(libro.createSheet(nombre), titulo, subtitulo, columnas);
        hojas.add(hoja);
        return hoja;
    }

    /** Genera el archivo .xlsx en memoria. */
    public byte[] generar() {
        hojas.forEach(Hoja::cerrar);
        try (libro; ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            libro.write(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo generar el archivo Excel", e);
        }
    }

    /** Respuesta HTTP para que el navegador descargue el archivo. */
    public static ResponseEntity<byte[]> descargar(byte[] contenido, String nombreArchivo) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(nombreArchivo).build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(contenido);
    }

    /** "del 01/10/2026 al 13/10/2026", "hasta el ...", o "todo el historial". */
    public static String describirPeriodo(LocalDate desde, LocalDate hasta) {
        DateTimeFormatter f = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        if (desde != null && hasta != null) return "del " + desde.format(f) + " al " + hasta.format(f);
        if (desde != null) return "desde el " + desde.format(f);
        if (hasta != null) return "hasta el " + hasta.format(f);
        return "todo el historial";
    }

    public class Hoja {
        private final Sheet hoja;
        private final Columna[] columnas;
        private int siguienteFila = FILA_ENCABEZADO + 1;
        private int filasTotal = 0;
        private boolean esResumen;
        private final java.util.Set<Integer> filasSeccion=new java.util.HashSet<>();
        private final List<String> notas = new ArrayList<>();
        private java.util.function.Consumer<XSSFSheet> presentacion;

        /** Ajustes locales de presentación, después de calcular anchos, alturas y filtros. */
        public Hoja presentacion(java.util.function.Consumer<XSSFSheet> ajustes) {
            presentacion = ajustes;
            return this;
        }

        private Hoja(Sheet hoja, String titulo, String subtitulo, Columna[] columnas) {
            this.hoja = hoja;
            this.columnas = columnas;

            hoja.setDisplayGridlines(false);
            hoja.setPrintGridlines(false);
            hoja.setDefaultRowHeightInPoints(24);
            hoja.setZoom(100);
            ((XSSFSheet) hoja).setTabColor(color("15364F"));
            hoja.createRow(0).setHeightInPoints(22);
            hoja.createRow(1).setHeightInPoints(16);
            hoja.createRow(2).setHeightInPoints(6);
            Row tituloFila = hoja.createRow(3);
            tituloFila.setHeightInPoints(27);
            Cell celdaTitulo = tituloFila.createCell(0);
            celdaTitulo.setCellValue(titulo);
            celdaTitulo.setCellStyle(estiloTitulo);

            Row subFila = hoja.createRow(4);
            subFila.setHeightInPoints(32);
            Cell celdaSub = subFila.createCell(0);
            celdaSub.setCellValue(subtitulo + "\nGenerado el " + LocalDateTime.now().format(GENERADO));
            celdaSub.setCellStyle(estiloSubtitulo);
            if (columnas.length > 1) {
                hoja.addMergedRegion(new CellRangeAddress(3, 3, 0, columnas.length - 1));
                hoja.addMergedRegion(new CellRangeAddress(4, 4, 0, columnas.length - 1));
            }

            hoja.createRow(5).setHeightInPoints(8);
            Row encabezado = hoja.createRow(FILA_ENCABEZADO);
            encabezado.setHeightInPoints(34);
            for (int i = 0; i < columnas.length; i++) {
                Cell c = encabezado.createCell(i);
                c.setCellValue(columnas[i].titulo());
                c.setCellStyle(estiloEncabezado);
            }
            hoja.createFreezePane(columnas.length > 6 ? 1 : 0, FILA_ENCABEZADO + 1);
            hoja.setRepeatingRows(new CellRangeAddress(FILA_ENCABEZADO, FILA_ENCABEZADO, -1, -1));
            hoja.setFitToPage(true);
            PrintSetup impresion = hoja.getPrintSetup();
            impresion.setLandscape(columnas.length > 6);
            impresion.setPaperSize(columnas.length > 12 ? PrintSetup.A3_PAPERSIZE : PrintSetup.A4_PAPERSIZE);
            impresion.setFitWidth((short) 1);
            impresion.setFitHeight((short) 0);
            hoja.setMargin(Sheet.LeftMargin, 0.3);
            hoja.setMargin(Sheet.RightMargin, 0.3);
            hoja.getFooter().setLeft("JD Refrigeración S.A.C.");
            hoja.getFooter().setRight("Página &P de &N");
        }

        /** Agrega una fila; cada valor se formatea según el tipo de su columna. null = celda vacía. */
        public Hoja fila(Object... valores) {
            Row fila = hoja.createRow(siguienteFila++);
            for (int i = 0; i < columnas.length; i++) {
                escribir(fila.createCell(i), i < valores.length ? valores[i] : null, columnas[i].tipo(), false);
            }
            return this;
        }

        /** Fila de totales en negrita (sin autofiltro). */
        public Hoja filaTotal(Object... valores) {
            // Deja una fila en blanco entre los datos y el primer total
            Row fila = hoja.createRow(siguienteFila + 1 + filasTotal++);
            fila.setHeightInPoints(28);
            for (int i = 0; i < columnas.length; i++) {
                escribir(fila.createCell(i), i < valores.length ? valores[i] : null, columnas[i].tipo(), true);
            }
            return this;
        }

        /** Resúmenes compactos: sin filtros sobre subtotales ni paneles que consuman espacio. */
        public Hoja resumen() { esResumen=true; hoja.createFreezePane(0,0);return this; }
        public Hoja seccion(String titulo) {
            Row fila=hoja.createRow(siguienteFila++); fila.setHeightInPoints(27);
            filasSeccion.add(fila.getRowNum());
            for(int i=0;i<columnas.length;i++) fila.createCell(i).setCellStyle(estiloSeccion);
            fila.getCell(0,Row.MissingCellPolicy.RETURN_NULL_AND_BLANK).setCellValue(titulo);
            if(columnas.length>1) hoja.addMergedRegion(new CellRangeAddress(fila.getRowNum(),fila.getRowNum(),0,columnas.length-1));
            return this;
        }
        public Hoja destacar(Object... valores) {
            Row fila=hoja.createRow(siguienteFila++); fila.setHeightInPoints(28);
            for(int i=0;i<columnas.length;i++) escribir(fila.createCell(i),i<valores.length?valores[i]:null,columnas[i].tipo(),true);
            return this;
        }

        public int cantidadFilas() {
            return siguienteFila - FILA_ENCABEZADO - 1;
        }

        /** Observaciones fuera del rango filtrable y sin alterar los registros del reporte. */
        public Hoja nota(String texto) {
            notas.add(texto);
            return this;
        }

        private void escribir(Cell celda, Object valor, Tipo tipo, boolean total) {
            Tipo formato = valor != null && !(valor instanceof Number) && !(valor instanceof Formula) && !(valor instanceof LocalDate)
                    ? Tipo.TEXTO : tipo;
            celda.setCellStyle(total ? estilosTotales[formato.ordinal()]
                    : estilosDatos[(celda.getRowIndex() - FILA_ENCABEZADO - 1) % 2][formato.ordinal()]);
            if (valor instanceof Formula f) {
                celda.setCellFormula(f.expresion());
                return;
            }
            if (valor == null) {
                return;
            }
            if (valor instanceof LocalDate d) {
                celda.setCellValue(d);
            } else if (valor instanceof Number n && tipo != Tipo.TEXTO) {
                celda.setCellValue(n instanceof BigDecimal b ? b.doubleValue() : n.doubleValue());
            } else if (valor instanceof Boolean b) {
                celda.setCellValue(b);
            } else {
                celda.setCellValue(String.valueOf(valor));
            }
        }

        private void cerrar() {
            if (!esResumen && cantidadFilas() > 0) {
                hoja.setAutoFilter(new CellRangeAddress(FILA_ENCABEZADO, siguienteFila - 1, 0, columnas.length - 1));
            }
            for(int i=0;i<columnas.length;i++) {
                hoja.autoSizeColumn(i);
                int min=columnas[i].tipo()==Tipo.MONEDA?16:columnas[i].tipo()==Tipo.FECHA?14:10;
                int max=columnas[i].tipo()==Tipo.TEXTO?36:columnas[i].tipo()==Tipo.MONEDA?20:16;
                String nombre=columnas[i].titulo().toLowerCase(java.util.Locale.ROOT);
                if(nombre.contains("cliente")||nombre.contains("proveedor")||nombre.contains("producto")||nombre.contains("concepto")) {min=28;max=46;}
                if(esResumen && i==0) {min=54;max=54;}
                if(nombre.contains("moneda")) {min=12;max=16;}
                hoja.setColumnWidth(i,Math.max(min*256,Math.min(hoja.getColumnWidth(i)+768,max*256)));
            }
            // Los rótulos de totales no se comprimen dentro de la estrecha columna de ID.
            for(int r=siguienteFila+1;r<=siguienteFila+filasTotal;r++) {
                Row total=hoja.getRow(r);if(total==null) continue;
                int fin=0;
                while(fin+1<columnas.length && total.getCell(fin+1,Row.MissingCellPolicy.RETURN_BLANK_AS_NULL)==null) fin++;
                if(fin>0) hoja.addMergedRegion(new CellRangeAddress(r,r,0,fin));
            }
            if (logo >= 0) {
                ClientAnchor ancla = libro.getCreationHelper().createClientAnchor();
                ancla.setCol1(0);
                ancla.setRow1(0);
                ancla.setAnchorType(ClientAnchor.AnchorType.MOVE_DONT_RESIZE);
                // El PNG corporativo no declara una resolución utilizable por resize().
                // Fijar sus dimensiones conserva la proporción y evita imágenes de tamaño cero.
                double restante = 190;
                int columnaFinal = 0;
                while (restante > hoja.getColumnWidthInPixels(columnaFinal)) {
                    restante -= hoja.getColumnWidthInPixels(columnaFinal++);
                }
                ancla.setCol2(columnaFinal);
                ancla.setDx2(org.apache.poi.util.Units.pixelToEMU((int)restante));
                ancla.setRow2(2);
                ancla.setDy2(org.apache.poi.util.Units.pixelToEMU(0));
                hoja.createDrawingPatriarch().createPicture(ancla, logo);
            }
            // El contenido determina la altura, sin cortar nombres ni inflar todos los registros.
            for(Row fila:hoja) {
                if(fila.getRowNum()<=FILA_ENCABEZADO || filasSeccion.contains(fila.getRowNum())) continue;
                int lineas=1;
                for(Cell celda:fila) if(celda.getCellType()==CellType.STRING) {
                    int capacidad=hoja.getColumnWidth(celda.getColumnIndex())/256;
                    for(var region:hoja.getMergedRegions()) if(region.isInRange(celda)) {
                        capacidad=0; for(int c=region.getFirstColumn();c<=region.getLastColumn();c++) capacidad+=hoja.getColumnWidth(c)/256;
                    }
                    int cantidad=0;
                    for(String parrafo:celda.getStringCellValue().split("\\R",-1))
                        cantidad+=Math.max(1,(int)Math.ceil((double)parrafo.length()/Math.max(1,capacidad-3)));
                    lineas=Math.max(lineas,cantidad);
                }
                fila.setHeightInPoints(Math.max(fila.getHeightInPoints(),15*lineas+8));
            }
            for (String nota : notas) {
                Row fila = hoja.createRow(hoja.getLastRowNum() + 2);
                Cell celda = fila.createCell(0);
                celda.setCellValue(nota);
                CellStyle estiloNota = libro.createCellStyle();
                estiloNota.cloneStyleFrom(estiloSubtitulo);
                estiloNota.setWrapText(true);
                celda.setCellStyle(estiloNota);
                if (columnas.length > 1) hoja.addMergedRegion(new CellRangeAddress(fila.getRowNum(), fila.getRowNum(), 0, columnas.length - 1));
                int capacidad = 0;
                for (int i = 0; i < columnas.length; i++) capacidad += hoja.getColumnWidth(i) / 256;
                fila.setHeightInPoints(15 * (float)Math.ceil((double)nota.length() / Math.max(1, capacidad - 2)) + 10);
            }
            libro.setPrintArea(libro.getSheetIndex(hoja), 0, columnas.length - 1, 0, hoja.getLastRowNum());
            if (presentacion != null) presentacion.accept((XSSFSheet) hoja);
        }
    }
}
