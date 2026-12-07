package com.bomerp.facturacion.pdf.service;

import com.bomerp.config.empresa.EmpresaProperties;
import com.bomerp.config.RecursoNoEncontradoException;
import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.facturacion.notacredito.entity.NotaCredito;
import com.bomerp.facturacion.notacredito.repository.NotaCreditoRepository;
import com.lowagie.text.*;
import com.lowagie.text.pdf.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.io.ByteArrayOutputStream;
import java.math.RoundingMode;

@Service
public class NotaCreditoPdfService {
    private final NotaCreditoRepository notas;
    private final EmpresaProperties empresa;
    public NotaCreditoPdfService(NotaCreditoRepository notas, EmpresaProperties empresa) {
        this.notas = notas; this.empresa = empresa;
    }
    @Transactional(readOnly = true)
    public byte[] descargar(Long id) {
        NotaCredito n = notas.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("Nota de crédito no encontrada"));
        return generar(n);
    }
    public byte[] generar(NotaCredito n) {
        var c = n.getComprobanteReferencia();
        var v = c.getVenta();
        var out = new ByteArrayOutputStream();
        Font normal = PdfEditorial.texto(9.5f);
        Font bold = PdfEditorial.negrita(10);
        try (Document d = new Document(PageSize.A4, 42, 42, 32, 52)) {
            PdfEditorial.preparar(PdfWriter.getInstance(d, out)); d.open();
            PdfEditorial.encabezado(d,empresa,"NOTA DE CRÉDITO ELECTRÓNICA",n.getSerie()+"-"+n.getNumero());
            DatosComprobantePdf.estado(d,n.getEstadoSunat(),n.getAmbienteEmision());
            DatosComprobantePdf.receptor(d,c);
            d.add(new Paragraph("FECHA DE EMISIÓN: " + DatosComprobantePdf.fecha(n.getFechaEmision()), normal));
            d.add(new Paragraph("MONEDA: " + DatosComprobantePdf.moneda(v), normal));
            d.add(new Paragraph("Comprobante de referencia: " + n.getNumeroComprobanteReferencia(), bold));
            d.add(new Paragraph((n.parcial() ? "Motivo (07 - Devolución por ítem): " : "Motivo (01 - Anulación de la operación): ") + n.getMotivo(), normal));
            PdfPTable tabla = new PdfPTable(new float[]{5,1,2}); tabla.setWidthPercentage(100); tabla.setSpacingBefore(18);
            PdfEditorial.cabecera(tabla,"Descripción",Element.ALIGN_LEFT);
            PdfEditorial.cabecera(tabla,"Cant.",Element.ALIGN_CENTER);
            PdfEditorial.cabecera(tabla,"Base sin IGV",Element.ALIGN_RIGHT);
            tabla.setHeaderRows(1);
            int fila=0;
            if (n.parcial()) {
                for (var item : n.getLineas()) {
                    PdfEditorial.item(tabla,item.getDescripcion(),Element.ALIGN_LEFT,fila);
                    PdfEditorial.item(tabla,String.valueOf(item.getCantidad()),Element.ALIGN_CENTER,fila);
                    PdfEditorial.item(tabla,item.getBase().setScale(2,RoundingMode.HALF_UP).toPlainString(),Element.ALIGN_RIGHT,fila++);
                }
            } else {
                for (var item : v.getDetalles()) {
                    PdfEditorial.item(tabla,item.getDescripcion(),Element.ALIGN_LEFT,fila);
                    PdfEditorial.item(tabla,String.valueOf(item.getCantidad()),Element.ALIGN_CENTER,fila);
                    PdfEditorial.item(tabla,item.calcularSubtotalDetalle().setScale(2,RoundingMode.HALF_UP).toPlainString(),Element.ALIGN_RIGHT,fila++);
                }
            }
            d.add(tabla);
            PdfPTable totales=new PdfPTable(new float[]{3,2});totales.setWidthPercentage(60);
            totales.setHorizontalAlignment(Element.ALIGN_RIGHT);totales.setSpacingBefore(14);
            totales.setKeepTogether(true);
            String[] etiquetas={"OP. GRAVADA:","IGV:","IMPORTE TOTAL DE LA NOTA:"};
            java.math.BigDecimal[] importes={n.calcularBase(),n.calcularIgv(),n.getTotal()};
            for(int i=0;i<etiquetas.length;i++) {
                for(String texto:new String[]{etiquetas[i],DatosComprobantePdf.dinero(v,importes[i])}) {
                    PdfPCell celda=new PdfPCell(new Phrase(texto,i==2?bold:normal));
                    celda.setBorder(Rectangle.NO_BORDER);celda.setPadding(4);celda.setHorizontalAlignment(Element.ALIGN_RIGHT);totales.addCell(celda);
                }
            }
            d.add(totales);
            Paragraph pie = new Paragraph((n.parcial() ? "Devolución parcial del comprobante de referencia. " : "Anulación total del comprobante de referencia. ") + "La devolución de dinero, si corresponde, se registra por separado en Cobranza. Conserve este PDF junto con el XML y la constancia CDR.",normal);
            pie.setSpacingBefore(22); d.add(pie);
            DatosComprobantePdf.cierre(d,empresa,v,"07",n.getSerie(),n.getNumero(),n.getFechaEmision(),
                    n.calcularIgv(),n.getTotal(),c,n.getEstadoSunat(),n.getAmbienteEmision(),n.getEnvio());
        } catch (Exception e) { throw new IllegalStateException("No se pudo generar el PDF de la nota de crédito",e); }
        return out.toByteArray();
    }
}
