package com.bomerp.facturacion.sunat.integration;

import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.config.empresa.EmpresaProperties;
import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.facturacion.notacredito.entity.NotaCredito;
import com.bomerp.ventas.detalleventa.entity.DetalleVenta;
import com.bomerp.ventas.venta.entity.Venta;
import io.github.project.openubl.xbuilder.content.models.common.Direccion;
import io.github.project.openubl.xbuilder.content.models.common.Firmante;
import io.github.project.openubl.xbuilder.content.models.common.Proveedor;
import io.github.project.openubl.xbuilder.content.models.standard.general.CreditNote;
import io.github.project.openubl.xbuilder.content.models.standard.general.CuotaDePago;
import io.github.project.openubl.xbuilder.content.models.standard.general.Detraccion;
import io.github.project.openubl.xbuilder.content.models.standard.general.DocumentoVentaDetalle;
import io.github.project.openubl.xbuilder.content.models.standard.general.FormaDePago;
import io.github.project.openubl.xbuilder.content.models.standard.general.Invoice;
import io.github.project.openubl.xbuilder.enricher.ContentEnricher;
import io.github.project.openubl.xbuilder.enricher.config.DateProvider;
import io.github.project.openubl.xbuilder.enricher.config.Defaults;
import io.github.project.openubl.xbuilder.renderer.TemplateProducer;
import io.github.project.openubl.xbuilder.signature.XMLSigner;
import io.github.project.openubl.xbuilder.signature.XmlSignatureHelper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/**
 * Arma y firma el XML UBL 2.1 que exige SUNAT para facturas, boletas y notas de crédito
 * (con xbuilder de OpenUBL: plantillas oficiales, catálogos y totales calculados).
 *
 * Precios: SGE-JD guarda el precio unitario SIN IGV y el descuento por línea; aquí cada línea
 * va con su valor unitario ya descontado y la operación gravada con IGV (código 10).
 */
class XmlComprobante {

    /** Catálogo 54 de SUNAT: mantenimiento y reparación de bienes muebles (servicios de JD). */
    private static final String BIEN_DETRAIDO_MANTENIMIENTO = "020";
    /** Catálogo 59: depósito en cuenta (la cuenta de detracciones del Banco de la Nación). */
    private static final String MEDIO_PAGO_DEPOSITO = "001";

    private final EmpresaProperties empresa;
    private final ContentEnricher enricher;
    private final TemplateProducer plantillas = new TemplateProducer();

    XmlComprobante(EmpresaProperties empresa) {
        this.empresa = empresa;
        Defaults defaults = Defaults.builder()
                .igvTasa(new BigDecimal("0.18")).icbTasa(new BigDecimal("0.5")).ivapTasa(new BigDecimal("0.04"))
                .build();
        DateProvider hoy = LocalDate::now;
        this.enricher = new ContentEnricher(defaults, hoy);
    }

    /** Nombre que SUNAT exige para el archivo: RUC-TIPO-SERIE-NUMERO (sin extensión). */
    String nombreArchivo(String tipoDocumento, String serie, String numero) {
        return empresa.ruc() + "-" + tipoDocumento + "-" + serie + "-" + Integer.parseInt(numero);
    }

    static String tipoDocumento(Comprobante c) {
        return c.getTipo() == Comprobante.TipoComprobante.FACTURA ? "01" : "03";
    }

    /** Factura (01) o boleta (03) de la venta del comprobante, firmada (bytes tal como se firmaron). */
    byte[] factura(Comprobante comprobante, CertificadoSunat certificado) {
        Venta venta = comprobante.getVenta();
        Invoice.InvoiceBuilder<?, ?> b = Invoice.builder()
                .tipoComprobante(tipoDocumento(comprobante))
                .serie(comprobante.getSerie())
                .numero(Integer.parseInt(comprobante.getNumero()))
                .fechaEmision(comprobante.getFechaEmision())
                .moneda(moneda(venta))
                .proveedor(proveedor())
                .firmante(firmante())
                .cliente(receptor(comprobante))
                .detalles(detalles(venta.getDetalles()));

        var condiciones=comprobante.condicionesPago();
        if (condiciones.tipo() == Venta.TipoPago.CREDITO) {
            if (condiciones.vencimiento() == null) throw new IllegalStateException("La factura a credito requiere fecha de vencimiento.");
            b.formaDePago(FormaDePago.builder()
                    .total(condiciones.pendiente())
                    .cuotas(condiciones.cuotas().stream().map(c -> CuotaDePago.builder().importe(c.getMonto()).fechaPago(c.getVencimiento()).build()).toList())
                    .build());
        }
        if (venta.getTipoDeduccion() == Venta.TipoDeduccion.DETRACCION && venta.getMontoDeduccion() != null) {
            b.detraccion(Detraccion.builder()
                    .medioDePago(comprobante.getMedioPagoDetraccion() != null ? comprobante.getMedioPagoDetraccion() : MEDIO_PAGO_DEPOSITO)
                    .cuentaBancaria(comprobante.getCuentaDetraccionesEmision() != null
                            ? comprobante.getCuentaDetraccionesEmision() : empresa.cuentaDetracciones())
                    .tipoBienDetraido(venta.getCodigoDetraccion() != null
                            ? venta.getCodigoDetraccion() : BIEN_DETRAIDO_MANTENIMIENTO)
                    .porcentaje(venta.getPorcentajeDeduccion().movePointLeft(2))
                    .monto(venta.getMontoDeduccion())
                    .build());
        }

        Invoice invoice = b.build();
        enricher.enrich(invoice);
        String contenido = plantillas.getInvoice().data(invoice).render();
        if (venta.getTipoDeduccion() == Venta.TipoDeduccion.DETRACCION) {
            contenido = detraccionEnMonedaNacional(contenido, venta.detraccionEnSoles());
        }
        return firmar(contenido, certificado);
    }

    /** xbuilder 5 usa la moneda del documento para SPOT; SUNAT exige PEN. Corregir ANTES de firmar. */
    private static String detraccionEnMonedaNacional(String xml, BigDecimal soles) {
        try {
            var fabrica = javax.xml.parsers.DocumentBuilderFactory.newInstance();
            fabrica.setNamespaceAware(true);
            fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            fabrica.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD, "");
            fabrica.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            var documento = fabrica.newDocumentBuilder().parse(new java.io.ByteArrayInputStream(
                    xml.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            String cbc = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";
            var terminos = documento.getElementsByTagNameNS(
                    "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2", "PaymentTerms");
            int corregidos = 0;
            for (int i = 0; i < terminos.getLength(); i++) {
                var termino = (org.w3c.dom.Element) terminos.item(i);
                var id = termino.getElementsByTagNameNS(cbc, "ID");
                if (id.getLength() == 0 || !"Detraccion".equals(id.item(0).getTextContent())) continue;
                var importes = termino.getElementsByTagNameNS(cbc, "Amount");
                if (importes.getLength() != 1) throw new IllegalStateException("Importe de detraccion ambiguo");
                var importe = (org.w3c.dom.Element) importes.item(0);
                importe.setAttribute("currencyID", "PEN");
                importe.setTextContent(soles.setScale(2, RoundingMode.HALF_UP).toPlainString());
                corregidos++;
            }
            if (corregidos != 1) throw new IllegalStateException("Falta el bloque de detraccion");
            var transformadores = javax.xml.transform.TransformerFactory.newInstance();
            transformadores.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD, "");
            transformadores.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
            var transformador = transformadores.newTransformer();
            transformador.setOutputProperty(javax.xml.transform.OutputKeys.ENCODING, "UTF-8");
            var salida = new java.io.StringWriter();
            transformador.transform(new javax.xml.transform.dom.DOMSource(documento), new javax.xml.transform.stream.StreamResult(salida));
            return salida.toString();
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo generar la detraccion en soles", e);
        }
    }

    /** Nota de crédito (07) que anula por completo el comprobante de referencia (catálogo 09: 01). */
    byte[] notaCredito(NotaCredito nota, CertificadoSunat certificado) {
        Comprobante original = nota.getComprobanteReferencia();
        Venta venta = original.getVenta();
        CreditNote creditNote = CreditNote.builder()
                .serie(nota.getSerie())
                .numero(Integer.parseInt(nota.getNumero()))
                .fechaEmision(nota.getFechaEmision())
                .moneda(moneda(venta))
                .proveedor(proveedor())
                .firmante(firmante())
                .cliente(receptor(original))
                .comprobanteAfectadoSerieNumero(original.getSerie() + "-" + Integer.parseInt(original.getNumero()))
                .comprobanteAfectadoTipo(tipoDocumento(original))
                .tipoNota(nota.getCodigoMotivo())
                .sustentoDescripcion(nota.getMotivo() == null || nota.getMotivo().isBlank() ? "Anulación de la operación" : nota.getMotivo())
                .detalles(nota.parcial() ? nota.getLineas().stream().map(l -> DocumentoVentaDetalle.builder()
                        .descripcion(l.getDescripcion()).unidadMedida(l.getUnidadMedida())
                        .cantidad(BigDecimal.valueOf(l.getCantidad()))
                        .precio(l.getBase().divide(BigDecimal.valueOf(l.getCantidad()),10,RoundingMode.HALF_UP)).build()).toList()
                        : detalles(venta.getDetalles()))
                .build();
        enricher.enrich(creditNote);
        if (nota.parcial()) {
            // Repartir los céntimos de IGV del comprobante original sin perderlos entre devoluciones sucesivas.
            BigDecimal diferencia = nota.calcularIgv().subtract(creditNote.getDetalles().stream()
                    .map(DocumentoVentaDetalle::getIgv).reduce(BigDecimal.ZERO, BigDecimal::add));
            for (var linea : creditNote.getDetalles()) {
                if (diferencia.signum() == 0) break;
                BigDecimal ajuste = diferencia.signum() < 0 ? diferencia.max(linea.getIgv().negate()) : diferencia;
                linea.setIgv(linea.getIgv().add(ajuste));
                linea.setTotalImpuestos(linea.getTotalImpuestos().add(ajuste));
                diferencia = diferencia.subtract(ajuste);
            }
            if (diferencia.signum() != 0) throw new IllegalStateException("No se pudo distribuir el IGV de la nota.");
            creditNote.getTotalImpuestos().setGravadoImporte(nota.calcularIgv());
            creditNote.getTotalImpuestos().setTotal(nota.calcularIgv());
            creditNote.getTotalImporte().setImporteSinImpuestos(nota.calcularBase());
            creditNote.getTotalImporte().setImporteConImpuestos(nota.getTotal());
            creditNote.getTotalImporte().setImporte(nota.getTotal());
        }
        return firmarNotaCredito(plantillas.getCreditNote().data(creditNote).render(), certificado, nota.getCodigoMotivo());
    }

    private static byte[] firmarNotaCredito(String xml, CertificadoSunat certificado, String motivo) {
        try {
            var factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            var documento = factory.newDocumentBuilder().parse(
                    new org.xml.sax.InputSource(new java.io.StringReader(xml)));
            var respuestas = documento.getElementsByTagNameNS(
                    "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2", "DiscrepancyResponse");
            if (respuestas.getLength() != 1) throw new IllegalStateException("Nota sin motivo único de anulación");
            var codigos = ((org.w3c.dom.Element) respuestas.item(0)).getElementsByTagNameNS(
                    "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2", "ResponseCode");
            if (codigos.getLength() != 1) throw new IllegalStateException("Nota sin código único de motivo");
            // xbuilder 5.0.2 imprime aquí el tipo del documento afectado (01/03).
            // La anulación total usa el motivo 01 del catálogo 09, también para boletas.
            // Corregir ANTES de firmar conserva la validez criptográfica del documento.
            codigos.item(0).setTextContent(motivo);
            return XmlSignatureHelper.getBytesFromDocument(XMLSigner.signXML(
                    documento, "SGEJD", certificado.certificado(), certificado.clavePrivada()));
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo firmar la nota de crédito: " + e.getMessage(), e);
        }
    }

    /**
     * Devuelve los bytes exactos del XML firmado (xbuilder lo serializa en ISO-8859-1). No se
     * convierten a String: re-codificar las tildes cambiaría el contenido y SUNAT respondería
     * "documento alterado" (el digest de la firma ya no coincide).
     */
    private static byte[] firmar(String xml, CertificadoSunat certificado) {
        try {
            var documento = XMLSigner.signXML(xml, "SGEJD", certificado.certificado(), certificado.clavePrivada());
            return XmlSignatureHelper.getBytesFromDocument(documento);
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo firmar el XML del comprobante: " + e.getMessage(), e);
        }
    }

    private Proveedor proveedor() {
        return Proveedor.builder()
                .ruc(empresa.ruc())
                .razonSocial(empresa.razonSocial())
                .direccion(Direccion.builder().direccion(empresa.direccion()).codigoLocal("0000").build())
                .build();
    }

    private Firmante firmante() {
        return Firmante.builder().ruc(empresa.ruc()).razonSocial(empresa.razonSocial()).build();
    }

    /**
     * Receptor tal como quedó al emitir el comprobante (editar el cliente después no lo cambia). La nota de
     * crédito usa el del comprobante que anula. Comprobantes sin esos datos (no debería haber tras la
     * migración) toman el cliente actual.
     */
    private static io.github.project.openubl.xbuilder.content.models.common.Cliente receptor(Comprobante c) {
        if (c.getReceptorNumDoc() == null) {
            return cliente(c.getVenta().getCliente());
        }
        return io.github.project.openubl.xbuilder.content.models.common.Cliente.builder()
                .tipoDocumentoIdentidad(c.getReceptorTipoDoc())
                .numeroDocumentoIdentidad(c.getReceptorNumDoc())
                .nombre(c.getReceptorNombre())
                .build();
    }

    /** Catálogo 06: 6 = RUC, 1 = DNI, 0 = sin documento (boletas menores). */
    private static io.github.project.openubl.xbuilder.content.models.common.Cliente cliente(Cliente c) {
        String tipo;
        String numero;
        if (c.getRuc() != null && !c.getRuc().isBlank()) {
            tipo = "6";
            numero = c.getRuc();
        } else if (c.getDni() != null && !c.getDni().isBlank()) {
            tipo = "1";
            numero = c.getDni();
        } else {
            tipo = "0";
            numero = "-";
        }
        return io.github.project.openubl.xbuilder.content.models.common.Cliente.builder()
                .tipoDocumentoIdentidad(tipo)
                .numeroDocumentoIdentidad(numero)
                .nombre(c.getNombreORazonSocial())
                .build();
    }

    /** Cada línea con su valor unitario sin IGV y ya descontado; servicios en ZZ, bienes en NIU. */
    private static List<DocumentoVentaDetalle> detalles(List<DetalleVenta> lineas) {
        return lineas.stream().map(d -> DocumentoVentaDetalle.builder()
                .descripcion(d.getDescripcion())
                .unidadMedida(d.getProducto().esServicio() ? "ZZ" : "NIU")
                .cantidad(BigDecimal.valueOf(d.getCantidad()))
                .precio(d.calcularSubtotalDetalle().divide(BigDecimal.valueOf(d.getCantidad()), 10, RoundingMode.HALF_UP))
                .build()).toList();
    }

    private static String moneda(Venta venta) {
        return venta.getMoneda() == Venta.Moneda.DOLARES ? "USD" : "PEN";
    }

    /** Lo que el cliente paga a JD: total menos detracción o retención (la cuota de una venta a crédito). */
    private static BigDecimal neto(Venta venta) {
        BigDecimal deduccion = venta.getMontoDeduccion() == null ? BigDecimal.ZERO : venta.getMontoDeduccion();
        return venta.calcularTotal().subtract(deduccion);
    }
}
