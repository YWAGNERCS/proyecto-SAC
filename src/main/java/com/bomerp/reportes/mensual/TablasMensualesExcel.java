package com.bomerp.reportes.mensual;

import com.bomerp.config.exportacion.ExcelBuilder;
import org.apache.poi.common.usermodel.HyperlinkType;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.*;

import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

/** Presentación exclusiva de las dos tablas de consulta del cierre mensual. */
final class TablasMensualesExcel {
    private static final String AZUL = "173B56", TEAL = "216873", TINTA = "253342";
    private final XSSFSheet hoja;
    private final XSSFWorkbook libro;
    private final Map<String, XSSFCellStyle> estilos = new HashMap<>();

    private TablasMensualesExcel(XSSFSheet hoja) {
        this.hoja = hoja;
        this.libro = hoja.getWorkbook();
    }

    static void operaciones(XSSFSheet hoja) {
        new TablasMensualesExcel(hoja).aplicar(
                new int[]{17, 8, 14, 24, 34, 12, 20, 16, 16, 15, 17, 22}, 8, 10,
                "Filtra por tipo, cliente o estado. Cada importe conserva su moneda.",
                "La inclusión corresponde al bloque de cada registro. No sume ventas y comprobantes de la misma operación.");
    }

    static void productos(XSSFSheet hoja) {
        new TablasMensualesExcel(hoja).aplicar(
                new int[]{17, 24, 34, 12, 40, 17, 12, 16, 15, 17}, 7, 9,
                "Filtra por documento, producto o tipo de servicio. Cada importe conserva su moneda.",
                "Una venta y su comprobante pueden mostrar el mismo detalle. Use el Resumen mensual para consultar los totales del cierre.");
    }

    private void aplicar(int[] anchos, int base, int total, String ayuda, String nota) {
        int columnas = anchos.length;
        int encabezado = ExcelBuilder.FILA_ENCABEZADO;
        int ultima = hoja.getLastRowNum();
        for (int c = 0; c < columnas; c++) hoja.setColumnWidth(c, anchos[c] * 256);
        hoja.setZoom(85);
        hoja.setTabColor(color(TEAL));

        // El logotipo ocupa las primeras columnas; la navegación queda a la derecha.
        bloque(0, columnas - 3, columnas - 1, "Volver al Resumen mensual",
                estilo("navegacion", null, "E7F1F5", AZUL, true, 11, HorizontalAlignment.RIGHT));
        var enlace = libro.getCreationHelper().createHyperlink(HyperlinkType.DOCUMENT);
        enlace.setAddress("'Resumen mensual'!A1");
        hoja.getRow(0).getCell(columnas - 3).setHyperlink(enlace);
        hoja.getRow(0).setHeightInPoints(26);

        String titulo = hoja.getRow(3).getCell(0).getStringCellValue();
        quitarCombinaciones(3);
        bloque(3, 0, columnas - 1, titulo,
                estilo("titulo", null, AZUL, "FFFFFF", true, 20, HorizontalAlignment.LEFT));
        hoja.getRow(3).setHeightInPoints(44);
        var subtitulo = hoja.getRow(4).getCell(0);
        String periodo = subtitulo.getStringCellValue();
        quitarCombinaciones(4);
        bloque(4, 0, columnas - 1, periodo,
                estilo("periodo", null, "E7F1F5", AZUL, false, 11, HorizontalAlignment.LEFT));
        hoja.getRow(4).setHeightInPoints(38);
        bloque(5, 0, columnas - 1, (ultima - encabezado) + " registros. " + ayuda,
                estilo("ayuda", null, "FFFFFF", "566574", false, 10, HorizontalAlignment.LEFT));
        hoja.getRow(5).setHeightInPoints(30);

        Row cabecera = hoja.getRow(encabezado);
        cabecera.setHeightInPoints(38);
        for (Cell celda : cabecera) {
            boolean importe = celda.getColumnIndex() >= base && celda.getColumnIndex() <= total;
            celda.setCellStyle(estilo(importe ? "cabeceraImporte" : "cabecera", null,
                    importe ? TEAL : AZUL, "FFFFFF", true, 11, HorizontalAlignment.LEFT));
        }
        for (int r = encabezado + 1; r <= ultima; r++) {
            Row fila = hoja.getRow(r);
            String fondo = (r - encabezado) % 2 == 1 ? "FFFFFF" : "F1F6F9";
            fila.setHeightInPoints(Math.max(34, fila.getHeightInPoints()));
            for (Cell celda : fila) {
                int c = celda.getColumnIndex();
                boolean numero = celda.getCellType() == CellType.NUMERIC;
                var alineacion = numero ? HorizontalAlignment.RIGHT : HorizontalAlignment.LEFT;
                String relleno = c == total ? "E5F2F2" : fondo;
                String tinta = c == total ? "145762" : TINTA;
                boolean negrita = c == total || c == 0;
                celda.setCellStyle(estilo("dato:" + celda.getCellStyle().getIndex() + ":" + relleno + ":" + c,
                        celda.getCellStyle(), relleno, tinta, negrita, 11, alineacion));
                if (c == 0) marcar(celda, "E7F0F8", AZUL);
                if (celda.getCellType() == CellType.STRING) {
                    String valor = celda.getStringCellValue();
                    int lineas = 0;
                    for (String parrafo : valor.split("\\R", -1))
                        lineas += Math.max(1, (int) Math.ceil((double) parrafo.length() / (anchos[c] - 5)));
                    fila.setHeightInPoints(Math.max(fila.getHeightInPoints(), lineas * 15 + 12));
                    if (valor.equals("No")) marcar(celda, "EEF1F4", "586878");
                    if (valor.equals("Sí")) marcar(celda, "E4F2ED", "215C4B");
                    if (valor.equals("BETA") || valor.equals("SIMULADO")) marcar(celda, "FFF3D8", "765619");
                }
            }
        }
        int pie = ultima + 2;
        bloque(pie, 0, columnas - 1, nota,
                estilo("nota", null, "E7F1F5", AZUL, false, 10, HorizontalAlignment.LEFT));
        hoja.getRow(pie).setHeightInPoints(32);
        hoja.createFreezePane(0, encabezado + 1);
        libro.setPrintArea(libro.getSheetIndex(hoja), 0, columnas - 1, 0, pie);
    }

    private void marcar(Cell celda, String fondo, String tinta) {
        celda.setCellStyle(estilo("marca:" + fondo + ":" + tinta, celda.getCellStyle(), fondo, tinta,
                true, 10, HorizontalAlignment.LEFT));
    }

    private XSSFCellStyle estilo(String clave, CellStyle original, String fondo, String tinta,
                                boolean negrita, int puntos, HorizontalAlignment alineacion) {
        return estilos.computeIfAbsent(clave, k -> {
            XSSFCellStyle s = libro.createCellStyle();
            if (original != null) s.cloneStyleFrom(original);
            XSSFFont fuente = libro.createFont();
            fuente.setFontName("Arial"); fuente.setFontHeightInPoints((short) puntos);
            fuente.setBold(negrita); fuente.setColor(color(tinta)); s.setFont(fuente);
            s.setFillForegroundColor(color(fondo)); s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            s.setVerticalAlignment(VerticalAlignment.CENTER); s.setAlignment(alineacion);
            s.setIndention((short) 1); s.setWrapText(true);
            s.setBorderBottom(BorderStyle.HAIR); s.setBottomBorderColor(color("DCE6ED"));
            return s;
        });
    }

    private void bloque(int fila, int inicio, int fin, String texto, CellStyle estilo) {
        Row r = hoja.getRow(fila); if (r == null) r = hoja.createRow(fila);
        for (int c = inicio; c <= fin; c++) {
            Cell celda = r.getCell(c, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
            celda.setCellStyle(estilo);
        }
        r.getCell(inicio, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK).setCellValue(texto);
        if (fin > inicio) hoja.addMergedRegion(new CellRangeAddress(fila, fila, inicio, fin));
    }

    private void quitarCombinaciones(int fila) {
        for (int i = hoja.getNumMergedRegions() - 1; i >= 0; i--)
            if (hoja.getMergedRegion(i).getFirstRow() == fila) hoja.removeMergedRegion(i);
    }

    private static XSSFColor color(String hex) {
        return new XSSFColor(HexFormat.of().parseHex(hex), new DefaultIndexedColorMap());
    }
}
