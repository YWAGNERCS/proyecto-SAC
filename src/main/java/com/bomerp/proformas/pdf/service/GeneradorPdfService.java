package com.bomerp.proformas.pdf.service;

import com.bomerp.config.empresa.EmpresaProperties;
import com.bomerp.proformas.proforma.entity.Proforma;
import com.bomerp.proformas.itemproforma.entity.ItemProforma;
import com.lowagie.text.*;
import com.lowagie.text.pdf.draw.LineSeparator;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;

@Service
public class GeneradorPdfService {

    private final EmpresaProperties empresa;
    public GeneradorPdfService(EmpresaProperties empresa) {
        this.empresa = empresa;
    }

    /**
     * PDF de la proforma en memoria (no deja archivos temporales). Lo usan el correo y la vista previa.
     * Lee el cliente y los ítems, así que se llama dentro de una transacción.
     *
     * @throws IllegalStateException si no se pudo armar el PDF
     */
    public byte[] generarProformaPdf(Proforma proforma) {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4, 32, 32, 26, 28)) {
            PdfWriter.getInstance(document, salida);
            document.open();

            // Tipografías
            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 19, Color.BLACK);
            Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, Color.DARK_GRAY);
            Font boldFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, Color.BLACK);
            Font normalFont = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, Color.BLACK);
            Font smallFont = FontFactory.getFont(FontFactory.HELVETICA, 8.5f, Color.DARK_GRAY);
            Font importeFont = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, Color.BLACK);
            Font encabezadoCompacto = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, Color.DARK_GRAY);
            String simbolo = proforma.getMoneda() == Proforma.Moneda.DOLARES ? "US$" : "S/";

            // Agregar Logo (desde resources si es posible, o usar texto si falla)
            try {
                // Desde el classpath: la ruta del disco no existe dentro de la imagen Docker de producción
                Image logo;
                try (java.io.InputStream in = GeneradorPdfService.class.getResourceAsStream("/static/images/logo.png")) {
                    if (in == null) throw new java.io.FileNotFoundException("static/images/logo.png");
                    logo = Image.getInstance(in.readAllBytes());
                }
                logo.scaleToFit(150, 150);
                logo.setAlignment(Element.ALIGN_RIGHT);
                document.add(logo);
            } catch (Exception e) {
                // Fallback si no encuentra el logo
                Paragraph fallback = new Paragraph(empresa.razonSocial(), titleFont);
                fallback.setAlignment(Element.ALIGN_RIGHT);
                document.add(fallback);
            }

            // Datos de JD (emisor)
            Paragraph emisor = new Paragraph(empresa.razonSocial() + " · RUC " + empresa.ruc() + "\n" + empresa.direccion(), smallFont);
            emisor.setAlignment(Element.ALIGN_RIGHT);
            emisor.setSpacingAfter(4f);
            document.add(emisor);

            // Título
            Paragraph titulo = new Paragraph("COTIZACIÓN COMERCIAL", titleFont);
            titulo.setSpacingAfter(5f);
            document.add(titulo);
            
            // Línea separadora
            document.add(new LineSeparator(0.5f, 100f, Color.LIGHT_GRAY, Element.ALIGN_CENTER, 0));
            
            // Datos generales
            document.add(new Paragraph("Nº de Cotización: " + proforma.getId(), boldFont));
            document.add(new Paragraph("Fecha de Emisión: " + proforma.getFechaEmision()
                    + "     Válido hasta: " + proforma.getFechaVencimiento(), normalFont));
            
            // Datos del cliente
            document.add(new Paragraph("Preparado para:", headerFont));
            var cliente = proforma.getCliente();
            document.add(new Paragraph(cliente.getNombreORazonSocial(), boldFont));
            if (cliente.getRuc() != null && !cliente.getRuc().isBlank()) {
                document.add(new Paragraph("RUC: " + cliente.getRuc(), normalFont));
            } else if (cliente.getDni() != null && !cliente.getDni().isBlank()) {
                document.add(new Paragraph("DNI: " + cliente.getDni(), normalFont));
            }
            if (cliente.getDireccion() != null && !cliente.getDireccion().isBlank()) {
                document.add(new Paragraph(cliente.getDireccion(), normalFont));
            }
            var cotizacion=proforma.getCotizacion();
            if(cotizacion!=null) {
                agregarDato(document,"Atención",cotizacion.getAtencion(),normalFont);
                agregarDato(document,"Referencia / proyecto",cotizacion.getReferencia(),normalFont);
            }
            
            // Tabla de productos
            PdfPTable table = new PdfPTable(6);
            table.setWidthPercentage(100);
            table.setWidths(new float[]{4f, 0.8f, 0.7f, 1.3f, 0.8f, 1.4f});
            table.setSpacingBefore(8f);
            table.setHeaderRows(1);
            
            // Cabeceras de tabla
            agregarCeldaCabecera(table, "Descripción", headerFont);
            agregarCeldaCabecera(table, "Unid.", encabezadoCompacto);
            agregarCeldaCabecera(table, "Cant.", encabezadoCompacto);
            agregarCeldaCabecera(table, "P. Unit", headerFont);
            agregarCeldaCabecera(table, "Dscto.", encabezadoCompacto);
            agregarCeldaCabecera(table, "Subtotal", headerFont);
            
            // Items
            String ambienteAnterior=null;
            for (ItemProforma item : proforma.getItems()) {
                String ambiente=item.getAmbiente();
                if((ambiente!=null&&!ambiente.isBlank()&&!ambiente.equals(ambienteAnterior))
                        ||(ambiente==null&&ambienteAnterior!=null)) {
                    PdfPCell seccion=new PdfPCell(new Phrase(ambiente==null?"General":ambiente,boldFont));
                    seccion.setColspan(6);seccion.setPadding(4);seccion.setBackgroundColor(new Color(245,245,245));table.addCell(seccion);
                }
                ambienteAnterior=ambiente;
                agregarCeldaItem(table, item.nombreParaCotizacion()
                        + (item.descripcionParaCotizacion() == null || item.descripcionParaCotizacion().isBlank() ? "" : "\n" + item.descripcionParaCotizacion()), normalFont, Element.ALIGN_LEFT);
                agregarCeldaItem(table,item.getUnidadMedida()==null?"-":item.getUnidadMedida(),importeFont,Element.ALIGN_CENTER);
                agregarCeldaItem(table, String.valueOf(item.getCantidad()), normalFont, Element.ALIGN_CENTER);
                agregarCeldaItem(table, simbolo + " " + item.getPrecioUnitario().setScale(2, java.math.RoundingMode.HALF_UP), importeFont, Element.ALIGN_RIGHT);
                agregarCeldaItem(table, item.getDescuentoPorcentaje().signum() > 0
                        ? item.getDescuentoPorcentaje().stripTrailingZeros().toPlainString() + " %" : "—",
                        normalFont, Element.ALIGN_CENTER);
                agregarCeldaItem(table, simbolo + " " + item.calcularSubtotalItem(), importeFont, Element.ALIGN_RIGHT);
            }
            document.add(table);
            
            // Tabla de Totales
            PdfPTable totalesTable = new PdfPTable(2);
            totalesTable.setWidthPercentage(40);
            totalesTable.setHorizontalAlignment(Element.ALIGN_RIGHT);
            totalesTable.setWidths(new float[]{1f, 1f});
            totalesTable.setSpacingBefore(5f);
            totalesTable.setKeepTogether(true);
            
            agregarCeldaTotal(totalesTable, "Subtotal:", normalFont);
            agregarCeldaTotal(totalesTable, simbolo + " " + proforma.calcularSubtotal(), importeFont);
            
            agregarCeldaTotal(totalesTable, "IGV (18%):", normalFont);
            agregarCeldaTotal(totalesTable, simbolo + " " + proforma.calcularIgv(), importeFont);
            
            agregarCeldaTotal(totalesTable, "TOTAL:", boldFont);
            agregarCeldaTotal(totalesTable, simbolo + " " + proforma.calcularTotal(), boldFont);
            
            document.add(totalesTable);

            PdfPTable condicionesTabla=new PdfPTable(2);condicionesTabla.setWidthPercentage(100);
            condicionesTabla.setSpacingBefore(7);condicionesTabla.setSplitLate(false);
            if(cotizacion!=null) {
                var clase = cotizacion.getClasificacionDetraccion();
                if (clase != null) agregarCondicion(condicionesTabla,"Detracción prevista",
                        clase == com.bomerp.catalogo.producto.entity.ClasificacionDetraccion.NO_SUJETO ? "Sin detracción"
                            : (cotizacion.getPorcentajeDetraccion()!=null?cotizacion.getPorcentajeDetraccion():clase.porcentaje()).stripTrailingZeros().toPlainString()+" % · Código "+clase.codigo()+" (sujeto a validación al facturar)",headerFont,normalFont);
                agregarCondicion(condicionesTabla,"Alcance del trabajo",cotizacion.getAlcance(),headerFont,normalFont);
                agregarCondicion(condicionesTabla,"No incluye / exclusiones",cotizacion.getExclusiones(),headerFont,normalFont);
                agregarCondicion(condicionesTabla,"Plazo de entrega",cotizacion.getPlazoEntrega(),headerFont,normalFont);
                agregarCondicion(condicionesTabla,"Plazo de ejecución",cotizacion.getPlazoEjecucion(),headerFont,normalFont);
                agregarCondicion(condicionesTabla,"Garantía",cotizacion.getGarantia(),headerFont,normalFont);
            }
            agregarCondicion(condicionesTabla,"Condiciones de pago",proforma.getCondicionesPago(),headerFont,normalFont);
            condicionesTabla.completeRow();
            if(condicionesTabla.size()>0)document.add(condicionesTabla);
            
            // Notas finales y Cuentas Bancarias
            Paragraph notas = new Paragraph("Términos y condiciones:\n- Los precios incluyen impuestos según se detalla.\n- Esta cotización es válida por el período indicado.\n- Para confirmar la orden, por favor envíe su orden de compra aprobada.", smallFont);
            notas.setSpacingBefore(6f);
            notas.setKeepTogether(true);
            notas.setSpacingAfter(4f);
            document.add(notas);


            // Cuentas bancarias para depósitos
            Font bancoHeaderFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.DARK_GRAY);
            Font bancoFont = FontFactory.getFont(FontFactory.HELVETICA, 9, Color.BLACK);

            PdfPTable tablaBancos = new PdfPTable(1);
            tablaBancos.setWidthPercentage(100);
            tablaBancos.setSpacingBefore(6f);
            tablaBancos.setKeepTogether(true);
            PdfPCell celdaBanco = new PdfPCell();
            celdaBanco.setBackgroundColor(new Color(248, 250, 252));
            celdaBanco.setBorderColor(new Color(226, 232, 240));
            celdaBanco.setPadding(8f);

            Paragraph tituloBancos = new Paragraph("Cuentas bancarias para depósitos y transferencias:", bancoHeaderFont);
            tituloBancos.setSpacingAfter(4f);
            celdaBanco.addElement(tituloBancos);

            agregarCuenta(celdaBanco, "BCP - cuenta en soles", empresa.cuentaBcp(), bancoFont);
            agregarCuenta(celdaBanco, "BCP - CCI", empresa.cciBcp(), bancoFont);
            agregarCuenta(celdaBanco, "Banco de la Nación - cuenta", empresa.cuentaNacion(), bancoFont);
            agregarCuenta(celdaBanco, "Banco de la Nación - cuenta de detracciones", empresa.cuentaDetracciones(), bancoFont);

            if (celdaBanco.getCompositeElements().size() > 1) {
                tablaBancos.addCell(celdaBanco);
                document.add(tablaBancos);
            }
            if(cotizacion!=null&&cotizacion.getFirmante()!=null&&!cotizacion.getFirmante().isBlank()) {
                PdfPTable firma=new PdfPTable(1);firma.setWidthPercentage(50);firma.setHorizontalAlignment(Element.ALIGN_LEFT);
                firma.setKeepTogether(true);firma.setSpacingBefore(8);
                PdfPCell celda=new PdfPCell();celda.setBorder(Rectangle.NO_BORDER);celda.setPadding(0);
                celda.addElement(new Paragraph("Atentamente,",normalFont));
                if(cotizacion.getFirmaImagen()!=null) {
                    String datos=cotizacion.getFirmaImagen();
                    Image imagen=Image.getInstance(java.util.Base64.getDecoder().decode(datos.substring(datos.indexOf(',')+1)));
                    imagen.scaleToFit(125,42);imagen.setSpacingBefore(3);imagen.setSpacingAfter(2);celda.addElement(imagen);
                } else {
                    Paragraph linea=new Paragraph("____________________________",smallFont);linea.setSpacingBefore(14);celda.addElement(linea);
                }
                celda.addElement(new Paragraph(cotizacion.getFirmante(),boldFont));
                if(cotizacion.getCargo()!=null)celda.addElement(new Paragraph(cotizacion.getCargo(),normalFont));
                celda.addElement(new Paragraph(empresa.razonSocial(),smallFont));firma.addCell(celda);document.add(firma);
            }
            
        } catch (Exception e) {
            throw new IllegalStateException("Error al generar el PDF de la cotización #" + proforma.getId(), e);
        }
        return salida.toByteArray();
    }
    private void agregarDato(Document documento,String etiqueta,String valor,Font fuente) throws DocumentException {
        if(valor!=null&&!valor.isBlank())documento.add(new Paragraph(etiqueta+": "+valor,fuente));
    }
    private void agregarCondicion(PdfPTable tabla,String titulo,String texto,Font encabezado,Font normal) {
        if(texto==null||texto.isBlank())return;
        PdfPCell celda=new PdfPCell();celda.setBorder(Rectangle.TOP);celda.setBorderColor(Color.LIGHT_GRAY);
        celda.setBorderWidth(.4f);celda.setPaddingTop(5);celda.setPaddingBottom(5);celda.setPaddingRight(12);celda.setPaddingLeft(0);
        Paragraph bloque=new Paragraph(titulo,encabezado);bloque.setLeading(12);
        bloque.add(new Chunk("\n"+texto,normal));celda.addElement(bloque);tabla.addCell(celda);
    }
    
    private void agregarCuenta(PdfPCell celda, String etiqueta, String cuenta, Font fuente) {
        if (cuenta != null && !cuenta.isBlank()) {
            celda.addElement(new Paragraph(etiqueta + ": " + cuenta.trim(), fuente));
        }
    }

    private void agregarCeldaCabecera(PdfPTable table, String texto, Font font) {
        PdfPCell celda = new PdfPCell(new Phrase(texto, font));
        celda.setBackgroundColor(new Color(230, 230, 230));
        celda.setPadding(5f);
        celda.setHorizontalAlignment(Element.ALIGN_CENTER);
        table.addCell(celda);
    }
    
    private void agregarCeldaItem(PdfPTable table, String texto, Font font, int alineacion) {
        PdfPCell celda = new PdfPCell(new Phrase(texto, font));
        celda.setPadding(5f);
        celda.setHorizontalAlignment(alineacion);
        table.addCell(celda);
    }
    
    private void agregarCeldaTotal(PdfPTable table, String texto, Font font) {
        PdfPCell celda = new PdfPCell(new Phrase(texto, font));
        celda.setBorder(Rectangle.NO_BORDER);
        celda.setPadding(3f);
        celda.setHorizontalAlignment(Element.ALIGN_RIGHT);
        table.addCell(celda);
    }
}
