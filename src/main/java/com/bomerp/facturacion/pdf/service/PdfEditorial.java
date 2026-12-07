package com.bomerp.facturacion.pdf.service;

import com.bomerp.config.empresa.EmpresaProperties;
import com.lowagie.text.*;
import com.lowagie.text.pdf.*;
import java.awt.Color;

/** Identidad editorial común a los comprobantes impresos de JD. */
final class PdfEditorial {
    static final Color TINTA = new Color(33,45,54);
    static final Color LINEA = new Color(205,213,220);
    static final Color SUAVE = new Color(245,246,247);
    private PdfEditorial() {}
    static Font texto(float size) { return FontFactory.getFont(FontFactory.HELVETICA,size,TINTA); }
    static Font negrita(float size) { return FontFactory.getFont(FontFactory.HELVETICA_BOLD,size,TINTA); }
    static void preparar(PdfWriter writer) {
        writer.setPageEvent(new PdfPageEventHelper() {
            @Override public void onEndPage(PdfWriter w,Document d) {
                var cb=w.getDirectContent();
                cb.setColorStroke(LINEA);cb.setLineWidth(.5f);cb.moveTo(d.left(),35);cb.lineTo(d.right(),35);cb.stroke();
                ColumnText.showTextAligned(cb,Element.ALIGN_LEFT,new Phrase("JD REFRIGERACIÓN S.A.C.",texto(8)),d.left(),23,0);
                ColumnText.showTextAligned(cb,Element.ALIGN_RIGHT,new Phrase("Página "+w.getPageNumber(),texto(8)),d.right(),23,0);
            }
        });
    }
    static void encabezado(Document d,EmpresaProperties empresa,String tipo,String numero) throws Exception {
        PdfPTable marca=new PdfPTable(new float[]{62,38});marca.setWidthPercentage(100);
        marca.setSpacingAfter(18);marca.setKeepTogether(true);
        PdfPCell top=new PdfPCell();top.setBorder(Rectangle.NO_BORDER);
        top.setPaddingTop(3);top.setPaddingBottom(3);top.setPaddingLeft(0);top.setPaddingRight(18);
        try(var in=PdfEditorial.class.getResourceAsStream("/static/images/logo.png")) {
            if(in!=null){Image logo=Image.getInstance(in.readAllBytes());logo.scaleToFit(158,47);logo.setSpacingAfter(10);top.addElement(logo);}
            else top.addElement(new Paragraph(empresa.razonSocial(),negrita(12)));
        }
        top.addElement(new Paragraph(empresa.razonSocial(),negrita(11)));
        top.addElement(new Paragraph(empresa.direccion(),texto(9.5f)));
        String contacto=java.util.stream.Stream.of(empresa.telefono(),empresa.correoContacto(),empresa.web())
                .filter(x->x!=null&&!x.isBlank()).collect(java.util.stream.Collectors.joining(" | "));
        if(!contacto.isBlank())top.addElement(new Paragraph(contacto,texto(8)));
        marca.addCell(top);
        PdfPCell recuadro=new PdfPCell();recuadro.setBorderWidth(1.3f);recuadro.setBorderColor(Color.BLACK);
        recuadro.setPadding(10);recuadro.setVerticalAlignment(Element.ALIGN_MIDDLE);
        Paragraph ruc=new Paragraph("RUC: "+empresa.ruc(),negrita(11));ruc.setAlignment(Element.ALIGN_CENTER);recuadro.addElement(ruc);
        String titulo=tipo.replace(" ELECTRÓNICA","\nELECTRÓNICA");
        Paragraph nombre=new Paragraph(titulo,negrita(tipo.startsWith("NOTA")?16:18));
        nombre.setAlignment(Element.ALIGN_CENTER);nombre.setSpacingBefore(5);nombre.setLeading(22);recuadro.addElement(nombre);
        Paragraph correlativo=new Paragraph(numero,FontFactory.getFont(FontFactory.HELVETICA_BOLD,15,new Color(190,28,28)));
        correlativo.setAlignment(Element.ALIGN_CENTER);correlativo.setSpacingBefore(6);recuadro.addElement(correlativo);
        marca.addCell(recuadro);d.add(marca);
    }
    static void cabecera(PdfPTable tabla,String texto,int alineacion) {
        PdfPCell celda=new PdfPCell(new Phrase(texto,negrita(9)));
        celda.setBorder(Rectangle.BOX);celda.setBorderWidth(.5f);celda.setBorderColor(Color.BLACK);celda.setPadding(7);
        celda.setBackgroundColor(new Color(232,232,232));
        celda.setHorizontalAlignment(alineacion);tabla.addCell(celda);
    }
    static void item(PdfPTable tabla,String texto,int alineacion,int fila) {
        PdfPCell celda=new PdfPCell(new Phrase(texto,texto(9.5f)));
        celda.setBorder(Rectangle.BOX);celda.setBorderWidth(.5f);celda.setBorderColor(Color.BLACK);celda.setPadding(7);
        celda.setVerticalAlignment(Element.ALIGN_TOP);celda.setHorizontalAlignment(alineacion);
        tabla.addCell(celda);
    }
}
