package com.bomerp.facturacion.pdf.service;

import com.bomerp.config.empresa.EmpresaProperties;
import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.facturacion.comprobante.entity.EnvioSunat;
import com.bomerp.ventas.venta.entity.Venta;
import com.lowagie.text.*;
import com.lowagie.text.pdf.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** Datos de emisión compartidos por facturas, boletas y notas. No modifica el documento ni sus saldos. */
final class DatosComprobantePdf {
    private DatosComprobantePdf() {}
    static String fecha(LocalDate fecha) {
        return fecha == null ? "No registrada" : fecha.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }
    static String moneda(Venta venta) { return venta.getMoneda()==Venta.Moneda.DOLARES?"DÓLARES (USD)":"SOLES (PEN)"; }
    static String dinero(Venta venta, BigDecimal monto) {
        return (venta.getMoneda()==Venta.Moneda.DOLARES?"US$ ":"S/ ")+decimal(monto);
    }
    static String decimal(BigDecimal monto) { return monto.setScale(2,RoundingMode.HALF_UP).toPlainString(); }
    static void receptor(Document d, Comprobante c) throws DocumentException {
        var cliente=c.getVenta().getCliente();
        boolean fijado=c.getReceptorNumDoc()!=null;
        String nombre=fijado?c.getReceptorNombre():cliente.getNombreORazonSocial();
        String numero=fijado?c.getReceptorNumDoc():cliente.getRuc()!=null?cliente.getRuc():cliente.getDni();
        String tipo=fijado?c.getReceptorTipoDoc():cliente.getRuc()!=null?"6":"1";
        String direccion=fijado?c.getReceptorDireccion():cliente.getDireccion();
        d.add(new Paragraph("SEÑOR(ES): "+nombre,PdfEditorial.negrita(10)));
        if(numero!=null&&!numero.isBlank())d.add(new Paragraph(("6".equals(tipo)?"RUC: ":"1".equals(tipo)?"DNI: ":"DOCUMENTO: ")+numero,PdfEditorial.texto(9.5f)));
        if(direccion!=null&&!direccion.isBlank())d.add(new Paragraph("DIRECCIÓN: "+direccion,PdfEditorial.texto(9.5f)));
    }
    static void estado(Document d,Comprobante.EstadoSunat estado,Comprobante.AmbienteEmision ambiente) throws DocumentException {
        boolean prueba=ambiente==Comprobante.AmbienteEmision.BETA||ambiente==Comprobante.AmbienteEmision.SIMULADO;
        boolean valido=ambiente==Comprobante.AmbienteEmision.PRODUCCION&&estado!=null&&estado.valido();
        String texto=prueba?"DOCUMENTO DE PRUEBA - SIN VALIDEZ TRIBUTARIA"
                :!valido?"SIN VALIDEZ TRIBUTARIA ACREDITADA":"";
        if(!texto.isEmpty()) {
            PdfPTable aviso=new PdfPTable(1);aviso.setWidthPercentage(100);aviso.setSpacingAfter(9);
            PdfPCell celda=new PdfPCell(new Phrase(texto,PdfEditorial.negrita(9)));
            celda.setPadding(7);celda.setBackgroundColor(new java.awt.Color(255,244,218));celda.setBorderWidth(.5f);
            aviso.addCell(celda);d.add(aviso);
        }
    }
    static void cierre(Document d,EmpresaProperties empresa,Venta venta,String tipo,String serie,String numero,
                       LocalDate fecha,BigDecimal igv,BigDecimal total,Comprobante receptor,
                       Comprobante.EstadoSunat estado,Comprobante.AmbienteEmision ambiente,EnvioSunat envio) throws Exception {
        Paragraph letras=new Paragraph("SON: "+importeEnLetras(total,venta.getMoneda()),PdfEditorial.negrita(9));
        letras.setSpacingBefore(9);letras.setSpacingAfter(9);d.add(letras);
        String resumen=resumen(envio.getXmlFirmado());
        PdfPTable pie=resumen==null?new PdfPTable(1):new PdfPTable(new float[]{1,5});
        pie.setWidthPercentage(100);pie.setKeepTogether(true);pie.setSpacingBefore(8);
        PdfPCell codigo=new PdfPCell();codigo.setBorder(Rectangle.NO_BORDER);codigo.setPadding(0);codigo.setPaddingRight(9);
        if(resumen!=null) {
            String tipoDoc=receptor.getReceptorTipoDoc();String numDoc=receptor.getReceptorNumDoc();
            if(numDoc==null) {
                var cliente=venta.getCliente();tipoDoc=cliente.getRuc()!=null?"6":cliente.getDni()!=null?"1":"0";
                numDoc=cliente.getRuc()!=null?cliente.getRuc():cliente.getDni()!=null?cliente.getDni():"";
            }
            String contenido=String.join("|",empresa.ruc(),tipo,serie,numero,decimal(igv),decimal(total),fecha.toString(),
                    tipoDoc==null?"0":tipoDoc,numDoc,resumen)+"|";
            var matriz=new com.google.zxing.qrcode.QRCodeWriter().encode(contenido,
                    com.google.zxing.BarcodeFormat.QR_CODE,200,200);
            byte[] pixeles=new byte[matriz.getWidth()*matriz.getHeight()];
            for(int y=0;y<matriz.getHeight();y++)for(int x=0;x<matriz.getWidth();x++)
                pixeles[y*matriz.getWidth()+x]=(byte)(matriz.get(x,y)?0:255);
            Image qr=Image.getInstance(matriz.getWidth(),matriz.getHeight(),1,8,pixeles);
            qr.scaleToFit(64,64);codigo.addElement(qr);
        }
        if(resumen!=null)pie.addCell(codigo);
        PdfPCell info=new PdfPCell();info.setBorder(Rectangle.NO_BORDER);info.setPadding(0);
        String nombre="07".equals(tipo)?"NOTA DE CRÉDITO ELECTRÓNICA":"01".equals(tipo)?"FACTURA ELECTRÓNICA":"BOLETA ELECTRÓNICA";
        info.addElement(new Paragraph("Representación impresa de la "+nombre+".",PdfEditorial.texto(8)));
        info.addElement(new Paragraph("Estado SUNAT: "+estado+" | Ambiente: "+(ambiente==null?"NO REGISTRADO":ambiente),PdfEditorial.texto(8)));
        if(resumen!=null)info.addElement(new Paragraph("Valor resumen: "+resumen,PdfEditorial.texto(7.5f)));
        else info.addElement(new Paragraph("XML firmado no disponible para mostrar el código QR.",PdfEditorial.texto(8)));
        info.addElement(new Paragraph("Conserve este PDF junto con el XML y la constancia de recepción (CDR).",PdfEditorial.texto(8)));
        pie.addCell(info);d.add(pie);
    }
    /** Solo utiliza el DigestValue del documento firmado, nunca inventa un hash. */
    static String resumen(byte[] xml) throws Exception {
        if(xml==null||xml.length==0)return null;
        var fabrica=javax.xml.parsers.DocumentBuilderFactory.newInstance();fabrica.setNamespaceAware(true);
        fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        fabrica.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD,"");
        fabrica.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
        var documento=fabrica.newDocumentBuilder().parse(new java.io.ByteArrayInputStream(xml));
        var referencias=documento.getElementsByTagNameNS(javax.xml.crypto.dsig.XMLSignature.XMLNS,"Reference");
        for(int i=0;i<referencias.getLength();i++) {
            var ref=(org.w3c.dom.Element)referencias.item(i);
            if(!ref.getAttribute("URI").isEmpty())continue;
            var digest=ref.getElementsByTagNameNS(javax.xml.crypto.dsig.XMLSignature.XMLNS,"DigestValue");
            if(digest.getLength()>0) {
                String valor=digest.item(0).getTextContent().replaceAll("\\s+","");
                if(!valor.isBlank())return valor;
            }
        }
        return null;
    }
    static String importeEnLetras(BigDecimal monto,Venta.Moneda moneda) {
        BigDecimal redondeado=monto.setScale(2,RoundingMode.HALF_UP);
        long entero=redondeado.setScale(0,RoundingMode.DOWN).longValueExact();
        return apocopar(letras(entero))+" CON "+String.format(java.util.Locale.ROOT,"%02d",redondeado.remainder(BigDecimal.ONE).movePointRight(2).intValue())
                +"/100 "+(moneda==Venta.Moneda.DOLARES?"DÓLARES AMERICANOS":"SOLES");
    }
    private static String letras(long n) {
        String[] unidades={"CERO","UNO","DOS","TRES","CUATRO","CINCO","SEIS","SIETE","OCHO","NUEVE","DIEZ","ONCE","DOCE","TRECE","CATORCE","QUINCE","DIECISÉIS","DIECISIETE","DIECIOCHO","DIECINUEVE","VEINTE","VEINTIUNO","VEINTIDÓS","VEINTITRÉS","VEINTICUATRO","VEINTICINCO","VEINTISÉIS","VEINTISIETE","VEINTIOCHO","VEINTINUEVE"};
        if(n<0)return "MENOS "+letras(-n);
        if(n<30)return unidades[(int)n];
        if(n<100)return new String[]{"","","","TREINTA","CUARENTA","CINCUENTA","SESENTA","SETENTA","OCHENTA","NOVENTA"}[(int)n/10]+(n%10==0?"":" Y "+letras(n%10));
        if(n==100)return "CIEN";
        if(n<1000)return new String[]{"","CIENTO","DOSCIENTOS","TRESCIENTOS","CUATROCIENTOS","QUINIENTOS","SEISCIENTOS","SETECIENTOS","OCHOCIENTOS","NOVECIENTOS"}[(int)n/100]+(n%100==0?"":" "+letras(n%100));
        if(n<1_000_000)return (n/1000==1?"MIL":apocopar(letras(n/1000))+" MIL")+(n%1000==0?"":" "+letras(n%1000));
        return (n/1_000_000==1?"UN MILLÓN":apocopar(letras(n/1_000_000))+" MILLONES")+(n%1_000_000==0?"":" "+letras(n%1_000_000));
    }
    private static String apocopar(String numero) { return numero.replaceAll("VEINTIUNO$","VEINTIÚN").replaceAll("UNO$","UN"); }
}
