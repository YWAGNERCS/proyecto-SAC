package com.bomerp.facturacion.sunat.integration;

import com.bomerp.catalogo.producto.entity.ClasificacionDetraccion;
import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.config.empresa.EmpresaProperties;
import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.facturacion.notacredito.entity.NotaCredito;
import com.bomerp.facturacion.pdf.service.GeneradorPdfFacturacionService;
import com.bomerp.ventas.detalleventa.entity.DetalleVenta;
import com.bomerp.ventas.tributos.DeduccionTributariaService;
import com.bomerp.ventas.tributos.TributosProperties;
import com.bomerp.ventas.venta.entity.Venta;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.concurrent.TimeUnit;
import javax.xml.crypto.dsig.XMLSignature;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMValidateContext;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Prueba real de generacion PDF + XML firmado, sin Oracle, credenciales ni conexion a SUNAT. */
class FacturaDetraccionCreditoTest {
    @TempDir static Path temporal;
    private static CertificadoSunat certificado;
    private static final EmpresaProperties EMPRESA = new EmpresaProperties("JD REFRIGERACIÓN - DEMO", "20000000001",
            "Dirección de demostración, Lima", "CUENTA-NUEVA-SERVIDOR", null, null, null,
            "BCP-DEMO", "CCI-DEMO", "NACION-GENERAL-DEMO");

    @BeforeAll
    static void certificadoExclusivoDePrueba() throws Exception {
        Path keytool = Path.of(System.getProperty("java.home"), "bin", "keytool.exe");
        if (!Files.exists(keytool)) keytool = Path.of(System.getProperty("java.home"), "bin", "keytool");
        Path almacen = temporal.resolve("solo-prueba.p12");
        Path log = temporal.resolve("keytool.log");
        Process proceso = new ProcessBuilder(keytool.toString(), "-genkeypair", "-alias", "demo", "-keyalg", "RSA",
                "-keysize", "2048", "-dname", "CN=SGE-JD PRUEBA SIN VALIDEZ", "-validity", "2", "-storetype", "PKCS12",
                "-keystore", almacen.toString(), "-storepass", "test-only-changeit", "-noprompt")
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        assertThat(proceso.waitFor(30, TimeUnit.SECONDS)).isTrue();
        assertThat(proceso.exitValue()).as(new String(Files.readAllBytes(log), java.nio.charset.StandardCharsets.ISO_8859_1)).isZero();
        certificado = CertificadoSunat.cargar(almacen.toString(), "test-only-changeit");
    }

    private static Comprobante factura(String moneda, String clase, String pago) {
        Cliente cliente = new Cliente(); cliente.setTipo(Cliente.TipoCliente.EMPRESA);
        cliente.setNombreORazonSocial("CLIENTE DE DEMOSTRACIÓN SAC"); cliente.setRuc("20100066603");
        cliente.setDireccion("Dirección fiscal de prueba, Lima");
        Producto servicio = new Producto(); servicio.setNombre("Servicio de demostración");
        servicio.setSector(Producto.Sector.SERVICIO); servicio.setMoneda(Producto.Moneda.valueOf(moneda));
        servicio.setClasificacionDetraccion(ClasificacionDetraccion.valueOf(clase));
        Venta venta = new Venta(); venta.setCliente(cliente); venta.setMoneda(Venta.Moneda.valueOf(moneda));
        venta.setTipoCambio(new BigDecimal("3.75")); venta.setFechaVenta(LocalDate.of(2026,11,26));
        venta.setTipoPago(Venta.TipoPago.valueOf(pago));
        if (venta.getTipoPago() == Venta.TipoPago.CREDITO) {
            venta.setDiasCredito(15); venta.setFechaLimitePago(LocalDate.of(2026,12,11));
        }
        venta.agregarDetalle(new DetalleVenta(servicio,1,new BigDecimal("1000")));
        new DeduccionTributariaService(new TributosProperties(new BigDecimal("12"),new BigDecimal("3"),new BigDecimal("700")))
                .aplicar(venta);
        Comprobante c = new Comprobante(); c.setVenta(venta); c.setTipo(Comprobante.TipoComprobante.FACTURA);
        c.setFechaEmision(venta.getFechaVenta()); c.setSerie("F001"); c.setNumero("00000001"); c.setTotal(venta.calcularTotal());
        c.fijarReceptor(cliente); c.setCuentaDetraccionesEmision("BN-DEMO-DEL-COMPROBANTE"); c.setMedioPagoDetraccion("001");
        c.registrarAmbiente(Comprobante.AmbienteEmision.SIMULADO);
        return c;
    }

    private static String texto(byte[] pdf) throws Exception {
        try (PdfReader r = new PdfReader(pdf)) {
            StringBuilder texto = new StringBuilder(); var extractor = new PdfTextExtractor(r);
            for (int i=1;i<=r.getNumberOfPages();i++) texto.append(extractor.getTextFromPage(i)).append(' ');
            assertThat(r.getNumberOfPages()).isEqualTo(1);
            return texto.toString().replaceAll("\\s+", " ");
        }
    }

    @ParameterizedTest
    @CsvSource({
        "SOLES,MANTENIMIENTO_REPARACION,CREDITO,020,12,142.00,1038.00,142.00,12_credito_soles",
        "SOLES,CONSTRUCCION,CREDITO,030,4,47.00,1133.00,47.00,4_credito_soles",
        "SOLES,MANTENIMIENTO_REPARACION,CONTADO,020,12,142.00,1038.00,142.00,12_contado_soles",
        "DOLARES,MANTENIMIENTO_REPARACION,CREDITO,020,12,141.60,1038.40,531.00,12_credito_dolares",
        "SOLES,INTERMEDIACION_LABORAL,CREDITO,012,12,142.00,1038.00,142.00,012_credito",
        "SOLES,MOVIMIENTO_CARGA,CREDITO,021,10,118.00,1062.00,118.00,021_credito",
        "SOLES,COMISION_MERCANTIL,CREDITO,024,10,118.00,1062.00,118.00,024_credito",
        "SOLES,FABRICACION_ENCARGO,CREDITO,025,10,118.00,1062.00,118.00,025_credito",
        "SOLES,TRANSPORTE_PERSONAS,CREDITO,026,10,118.00,1062.00,118.00,026_credito",
        "SOLES,BENEFICIO_MINERALES,CREDITO,044,12,142.00,1038.00,142.00,044_credito"
    })
    void coincideElPdfConElXmlYLaFirmaEsValida(String moneda, String clase, String pago, String codigo,
            String tasa, String deduccion, String neto, String soles, String nombre) throws Exception {
        Comprobante c = factura(moneda,clase,pago);
        byte[] pdf = new GeneradorPdfFacturacionService(EMPRESA).generarFacturaPdfBytes(c);
        Files.write(Path.of("target/factura_detraccion_"+nombre+".pdf"),pdf);
        String texto = texto(pdf);
        assertThat(texto).contains("SIN VALIDEZ TRIBUTARIA", "Código de bien/servicio: " + codigo,
                "Porcentaje: " + tasa + " %", "BN-DEMO-DEL-COMPROBANTE", "001 - Depósito en cuenta", neto, "Monto a depositar en soles: S/ " + soles);
        assertThat(texto).doesNotContain("CUENTA-NUEVA-SERVIDOR", "NACION-GENERAL-DEMO");
        if (pago.equals("CREDITO")) assertThat(texto).contains("Crédito", "15 días", "11/12/2026", "Cuota 001");
        else assertThat(texto).contains("Forma de pago: Contado").doesNotContain("Cuota 001");

        byte[] xml = new XmlComprobante(EMPRESA).factura(c,certificado);
        ValidadorXmlSunat.validar("20000000001-01-F001-1", xml, c.getTotal());
        var factory = DocumentBuilderFactory.newInstance(); factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var doc = factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        var xpath = XPathFactory.newInstance().newXPath();
        String spot = "//*[local-name()='PaymentTerms'][*[local-name()='ID']='Detraccion']";
        assertThat(xpath.evaluate(spot+"/*[local-name()='Amount']/@currencyID", doc)).isEqualTo("PEN");
        assertThat(new BigDecimal(xpath.evaluate(spot+"/*[local-name()='Amount']", doc))).isEqualByComparingTo(soles);
        assertThat(xpath.evaluate(spot+"/*[local-name()='PaymentMeansID']", doc)).isEqualTo(codigo);
        assertThat(new BigDecimal(xpath.evaluate(spot+"/*[local-name()='PaymentPercent']", doc))).isEqualByComparingTo(tasa);
        assertThat(xpath.evaluate("//*[local-name()='PaymentMeans']/*[local-name()='PayeeFinancialAccount']/*[local-name()='ID']",doc))
                .isEqualTo("BN-DEMO-DEL-COMPROBANTE");
        assertThat(xpath.evaluate("//*[local-name()='InvoiceTypeCode']/@listID", doc)).isEqualTo("1001");
        if (pago.equals("CREDITO")) {
            String credito = "//*[local-name()='PaymentTerms'][*[local-name()='PaymentMeansID']='Credito']";
            assertThat(new BigDecimal(xpath.evaluate(credito+"/*[local-name()='Amount']", doc))).isEqualByComparingTo(neto);
            assertThat(xpath.evaluate("//*[local-name()='PaymentDueDate']",doc)).isEqualTo("2026-12-11");
        }
        assertThat(c.getVenta().getMontoDeduccion()).isEqualByComparingTo(deduccion);
        assertThat(c.getVenta().calcularNetoACobrar()).isEqualByComparingTo(neto);
        var firma = doc.getElementsByTagNameNS(XMLSignature.XMLNS,"Signature").item(0);
        var contexto = new DOMValidateContext(certificado.certificado().getPublicKey(),firma);
        // Compatibilidad con la firma existente de xbuilder; solo en este contexto de verificacion.
        contexto.setProperty("org.jcp.xml.dsig.secureValidation", false);
        assertThat(XMLSignatureFactory.getInstance("DOM").unmarshalXMLSignature(contexto).validate(contexto)).isTrue();
        Files.write(Path.of("target/factura_detraccion_"+nombre+".pdf"),pdf);
        Files.write(Path.of("target/factura_detraccion_"+nombre+".xml"),xml);
    }

    @Test
    void reproduceLaFacturaModeloDeJDConLaCuotaYElXmlFirmado() throws Exception {
        Comprobante c = factura("SOLES", "OTROS_SERVICIOS_EMPRESARIALES", "CREDITO");
        Venta v = c.getVenta();
        v.getDetalles().clear();
        Producto servicio = new Producto(); servicio.setSector(Producto.Sector.SERVICIO);
        servicio.setClasificacionDetraccion(ClasificacionDetraccion.OTROS_SERVICIOS_EMPRESARIALES);
        servicio.setNombre("Suministro y cambio de componentes - ejemplo de prueba");
        v.agregarDetalle(new DetalleVenta(servicio, 1, new BigDecimal("120")));
        v.agregarDetalle(new DetalleVenta(servicio, 1, new BigDecimal("600")));
        v.setFechaVenta(LocalDate.of(2026,11,25));v.setDiasCredito(61);v.setFechaLimitePago(LocalDate.of(2027,1,25));
        new DeduccionTributariaService(new TributosProperties(new BigDecimal("12"),new BigDecimal("3"),new BigDecimal("700"))).aplicar(v);
        c.setTotal(v.calcularTotal());c.setFechaEmision(v.getFechaVenta());c.setCuentaDetraccionesEmision("00024016395");c.setMedioPagoDetraccion("003");
        assertThat(v.calcularSubtotal()).isEqualByComparingTo("720.00");assertThat(v.calcularIgv()).isEqualByComparingTo("129.60");
        assertThat(v.calcularTotal()).isEqualByComparingTo("849.60");assertThat(v.getMontoDeduccion()).isEqualByComparingTo("102.00");
        assertThat(v.detraccionEnSoles()).isEqualByComparingTo("102.00");assertThat(v.calcularNetoACobrar()).isEqualByComparingTo("747.60");
        byte[] pdf = new GeneradorPdfFacturacionService(EMPRESA).generarFacturaPdfBytes(c);
        assertThat(texto(pdf)).contains("022", "003 - Transferencia de fondos", "00024016395", "102.00", "747.60", "25/01/2027", "SIN VALIDEZ TRIBUTARIA");
        byte[] xml = new XmlComprobante(EMPRESA).factura(c,certificado);
        var f = DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        var doc=f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));var xp=XPathFactory.newInstance().newXPath();
        String spot="//*[local-name()='PaymentTerms'][*[local-name()='ID']='Detraccion']";
        String credito="//*[local-name()='PaymentTerms'][*[local-name()='PaymentMeansID']='Credito']";
        assertThat(new BigDecimal(xp.evaluate(spot+"/*[local-name()='Amount']",doc))).isEqualByComparingTo("102.00");
        assertThat(xp.evaluate(spot+"/*[local-name()='PaymentMeansID']",doc)).isEqualTo("022");
        assertThat(xp.evaluate("//*[local-name()='PaymentMeans']/*[local-name()='PaymentMeansCode']",doc)).isEqualTo("003");
        assertThat(new BigDecimal(xp.evaluate(credito+"/*[local-name()='Amount']",doc))).isEqualByComparingTo("747.60");
        assertThat(xp.evaluate("//*[local-name()='PaymentDueDate']",doc)).isEqualTo("2027-01-25");
        var contexto=new DOMValidateContext(certificado.certificado().getPublicKey(),doc.getElementsByTagNameNS(XMLSignature.XMLNS,"Signature").item(0));contexto.setProperty("org.jcp.xml.dsig.secureValidation",false);
        assertThat(XMLSignatureFactory.getInstance("DOM").unmarshalXMLSignature(contexto).validate(contexto)).isTrue();
        Files.write(Path.of("target/factura_modelo_jd_prueba.pdf"),pdf);
    }

    @Test
    void conservaElImporteEnteroDeUnaVentaHistorica() throws Exception {
        Comprobante c = factura("SOLES","MANTENIMIENTO_REPARACION","CREDITO");
        c.getVenta().setMontoDetraccionSoles(null); c.getVenta().setMontoDeduccion(new BigDecimal("142.00"));
        String pdf=texto(new GeneradorPdfFacturacionService(EMPRESA).generarFacturaPdfBytes(c));
        assertThat(pdf).contains("142.00","1038.00");
        assertThat(c.getVenta().getMontoDeduccion()).isEqualByComparingTo("142.00");
    }

    @Test
    void noPresentaUnaVentaACreditoComoContadoSiFaltaElVencimiento() {
        Comprobante c = factura("SOLES","MANTENIMIENTO_REPARACION","CREDITO");
        c.getVenta().setFechaLimitePago(null);
        assertThatThrownBy(() -> new XmlComprobante(EMPRESA).factura(c,certificado)).hasMessageContaining("vencimiento");
    }

    @ParameterizedTest
    @CsvSource({"FACTURA,F001,01","BOLETA,B001,03"})
    void comprobanteOrdinarioTieneTipoTotalYFirmaCorrectos(String tipo,String serie,String codigo) throws Exception {
        Comprobante c=factura("SOLES","NO_SUJETO","CONTADO");
        c.setTipo(Comprobante.TipoComprobante.valueOf(tipo));c.setSerie(serie);
        byte[] xml=new XmlComprobante(EMPRESA).factura(c,certificado);
        ValidadorXmlSunat.validar("20000000001-"+codigo+"-"+serie+"-1", xml, c.getTotal());
        var factory=DocumentBuilderFactory.newInstance();factory.setNamespaceAware(true);
        var doc=factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));var xp=XPathFactory.newInstance().newXPath();
        assertThat(xp.evaluate("//*[local-name()='InvoiceTypeCode']",doc)).isEqualTo(codigo);
        assertThat(xp.evaluate("//*[local-name()='InvoiceTypeCode']/@listID",doc)).isEqualTo("0101");
        assertThat(new BigDecimal(xp.evaluate("//*[local-name()='LegalMonetaryTotal']/*[local-name()='PayableAmount']",doc))).isEqualByComparingTo(c.getTotal());
        assertThat(xp.evaluate("count(//*[local-name()='PaymentTerms'][*[local-name()='ID']='Detraccion'])",doc)).isEqualTo("0");
        verificarFirma(doc);
    }

    @ParameterizedTest
    @CsvSource({"SOLES,FACTURA,F001,FC01,01","DOLARES,FACTURA,F001,FC01,01","SOLES,BOLETA,B001,BC01,03"})
    void notaCreditoFirmadaAnulaElOriginalConSuReceptorYMoneda(String moneda,String tipo,String serie,String serieNota,String codigo) throws Exception {
        Comprobante c=factura(moneda,"NO_SUJETO","CREDITO");
        c.setTipo(Comprobante.TipoComprobante.valueOf(tipo));c.setSerie(serie);
        c.getVenta().getCliente().setNombreORazonSocial("Nombre cambiado después de emitir");
        var nota=new NotaCredito();nota.setComprobanteReferencia(c);nota.setSerie(serieNota);nota.setNumero("00000001");
        nota.setFechaEmision(LocalDate.of(2026,11,28));nota.setMotivo("Anulación total de prueba");nota.setTotal(c.getTotal());
        byte[] xml=new XmlComprobante(EMPRESA).notaCredito(nota,certificado);
        ValidadorXmlSunat.validar("20000000001-07-"+serieNota+"-1", xml, nota.getTotal());
        var factory=DocumentBuilderFactory.newInstance();factory.setNamespaceAware(true);
        var doc=factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));var xp=XPathFactory.newInstance().newXPath();
        String referencia="//*[local-name()='BillingReference']/*[local-name()='InvoiceDocumentReference']";
        assertThat(doc.getDocumentElement().getLocalName()).isEqualTo("CreditNote");
        assertThat(xp.evaluate(referencia+"/*[local-name()='ID']",doc)).isEqualTo(serie+"-1");
        assertThat(xp.evaluate(referencia+"/*[local-name()='DocumentTypeCode']",doc)).isEqualTo(codigo);
        assertThat(xp.evaluate("//*[local-name()='DiscrepancyResponse']/*[local-name()='ResponseCode']",doc)).isEqualTo("01");
        assertThat(xp.evaluate("//*[local-name()='DocumentCurrencyCode']",doc)).isEqualTo(moneda.equals("SOLES")?"PEN":"USD");
        assertThat(new BigDecimal(xp.evaluate("//*[local-name()='LegalMonetaryTotal']/*[local-name()='PayableAmount']",doc))).isEqualByComparingTo(nota.getTotal());
        assertThat(new String(xml,java.nio.charset.StandardCharsets.ISO_8859_1)).contains("CLIENTE DE DEMOSTRACIÓN SAC").doesNotContain("Nombre cambiado después de emitir");
        verificarFirma(doc);
    }

    @ParameterizedTest
    @CsvSource({"FACTURA,F001,FC01,01", "BOLETA,B001,BC01,03"})
    void notaParcialFirmaSoloLasLineasDevueltas(String tipo,String serie,String serieNota,String codigo) throws Exception {
        var c=factura("SOLES","NO_SUJETO","CREDITO"); c.setTipo(Comprobante.TipoComprobante.valueOf(tipo));c.setSerie(serie);
        var n=new NotaCredito();n.setComprobanteReferencia(c);n.setSerie(serieNota);n.setNumero("2");n.setCodigoMotivo("07");
        n.setMotivo("Devolución por ítem de prueba");n.setTotal(new java.math.BigDecimal("295.00"));
        var l=new com.bomerp.facturacion.notacredito.entity.LineaNotaCredito();l.setDetalleVentaId(1L);l.setDescripcion("Servicio devuelto");
        l.setUnidadMedida("ZZ");l.setCantidad(1);l.setBase(new java.math.BigDecimal("250.00"));n.getLineas().add(l);
        var factory=DocumentBuilderFactory.newInstance();factory.setNamespaceAware(true);
        byte[] xmlNota=new XmlComprobante(EMPRESA).notaCredito(n,certificado);
        ValidadorXmlSunat.validar("20000000001-07-"+serieNota+"-2", xmlNota, n.getTotal());
        var doc=factory.newDocumentBuilder().parse(new ByteArrayInputStream(xmlNota));
        var xp=XPathFactory.newInstance().newXPath();
        assertThat(xp.evaluate("//*[local-name()='DiscrepancyResponse']/*[local-name()='ResponseCode']",doc)).isEqualTo("07");
        assertThat(xp.evaluate("//*[local-name()='InvoiceDocumentReference']/*[local-name()='DocumentTypeCode']",doc)).isEqualTo(codigo);
        assertThat(xp.evaluate("count(//*[local-name()='CreditNoteLine'])",doc)).isEqualTo("1");
        assertThat(xp.evaluate("//*[local-name()='PayableAmount']",doc)).isEqualTo("295.00");
        verificarFirma(doc);
    }

    @org.junit.jupiter.api.Test
    void facturaFirmadaIncluyeLasCuotasPactadas() throws Exception {
        var c=factura("SOLES","NO_SUJETO","CREDITO");var v=c.getVenta();
        v.setFechaVenta(java.time.LocalDate.now());
        v.pactarCuotas(java.util.List.of(new com.bomerp.ventas.venta.entity.CuotaCredito(java.time.LocalDate.now().plusDays(30),new BigDecimal("590")),new com.bomerp.ventas.venta.entity.CuotaCredito(java.time.LocalDate.now().plusDays(60),new BigDecimal("590"))));
        var pdfCuotas=new GeneradorPdfFacturacionService(EMPRESA).generarFacturaPdfBytes(c);
        java.nio.file.Files.createDirectories(java.nio.file.Path.of("target/revision-cuotas"));
        java.nio.file.Files.write(java.nio.file.Path.of("target/revision-cuotas/factura-cuotas.pdf"),pdfCuotas);
        assertThat(texto(pdfCuotas)).contains("Cuota 001", "Cuota 002", "590.00");
        byte[] xml=new XmlComprobante(EMPRESA).factura(c,certificado);
        ValidadorXmlSunat.validar("20000000001-01-F001-1", xml, c.getTotal());
        var f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);var d=f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        var x=XPathFactory.newInstance().newXPath();
        assertThat(x.evaluate("count(//*[local-name()='PaymentMeansID'][starts-with(text(),'Cuota')])",d)).isEqualTo("2");
        assertThat(x.evaluate("//*[local-name()='PaymentTerms'][*[local-name()='PaymentMeansID']='Cuota002']/*[local-name()='Amount']",d)).isEqualTo("590.00");
        verificarFirma(d);
    }
    @ParameterizedTest
    @CsvSource({
        "version,la versión UBL",
        "estructura,estructura UBL",
        "cantidad,mayor que cero",
        "subtotal,suma de los productos",
        "firma,firma digital",
        "ruc,RUC de cliente",
        "cuota,cuotas no suman",
        "moneda,moneda incorrecta"
    })
    void validacionLocalDetectaErroresAntesDelEnvio(String caso, String mensaje) throws Exception {
        var c=factura("SOLES","MANTENIMIENTO_REPARACION","CREDITO");
        byte[] xml=new XmlComprobante(EMPRESA).factura(c,certificado);
        var f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);
        var d=f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        var xp=XPathFactory.newInstance().newXPath();
        String expresion=switch(caso) {
            case "version" -> "/*/*[local-name()='UBLVersionID']";
            case "estructura" -> "/*/*[local-name()='LegalMonetaryTotal']/*[local-name()='PayableAmount']";
            case "cantidad" -> "//*[local-name()='InvoicedQuantity']";
            case "subtotal" -> "//*[local-name()='InvoiceLine']/*[local-name()='LineExtensionAmount']";
            case "firma" -> "//*[local-name()='Item']/*[local-name()='Description']";
            case "ruc" -> "//*[local-name()='AccountingCustomerParty']//*[local-name()='PartyIdentification']/*[local-name()='ID']";
            case "cuota" -> "//*[local-name()='PaymentTerms'][*[local-name()='PaymentMeansID']='Cuota001']/*[local-name()='Amount']";
            default -> "//*[local-name()='PaymentTerms'][*[local-name()='ID']='Detraccion']/*[local-name()='Amount']";
        };
        var nodo=(org.w3c.dom.Element)xp.evaluate(expresion,d,javax.xml.xpath.XPathConstants.NODE);
        switch(caso) {
            case "version" -> nodo.setTextContent("2.0");
            case "estructura" -> nodo.getParentNode().removeChild(nodo);
            case "cantidad" -> nodo.setTextContent("0");
            case "subtotal" -> nodo.setTextContent("999.00");
            case "firma" -> nodo.setTextContent("Descripción alterada después de firmar");
            case "ruc" -> nodo.setTextContent("12345678");
            case "cuota" -> nodo.setTextContent("1.00");
            default -> nodo.setAttribute("currencyID","USD");
        }
        var out=new java.io.ByteArrayOutputStream();
        javax.xml.transform.TransformerFactory.newInstance().newTransformer().transform(new javax.xml.transform.dom.DOMSource(d),new javax.xml.transform.stream.StreamResult(out));
        assertThatThrownBy(()->ValidadorXmlSunat.validar("20000000001-01-F001-1",out.toByteArray(),c.getTotal()))
                .isInstanceOf(ValidadorXmlSunat.XmlInvalido.class).hasMessageContaining(mensaje);
    }

    @Test
    void validacionLocalRechazaXmlExternoYTotalesDistintosSinCambiarLosBytes() throws Exception {
        var c=factura("SOLES","NO_SUJETO","CONTADO");
        byte[] xml=new XmlComprobante(EMPRESA).factura(c,certificado);byte[] copia=xml.clone();
        ValidadorXmlSunat.validar("20000000001-01-F001-1",xml,c.getTotal());
        assertThat(xml).containsExactly(copia);
        assertThatThrownBy(()->ValidadorXmlSunat.validar("20000000001-01-F001-1",xml,c.getTotal().add(BigDecimal.ONE)))
                .hasMessageContaining("comprobante guardado");
        assertThatThrownBy(()->ValidadorXmlSunat.validar("20000000002-01-F001-1",xml,c.getTotal()))
                .hasMessageContaining("RUC emisor");
        byte[] externo="<!DOCTYPE x [<!ENTITY e SYSTEM 'http://127.0.0.1:1/externo'>]><x>&e;</x>".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        assertThatThrownBy(()->ValidadorXmlSunat.validar("20000000001-01-F001-1",externo,c.getTotal()))
                .isInstanceOf(ValidadorXmlSunat.XmlInvalido.class);
    }

    @Test
    void xmlInvalidoNuncaLlamaASunatNiSeConfundeConUnRechazoTributario() throws Exception {
        var c=factura("SOLES","NO_SUJETO","CONTADO");
        byte[] valido=new XmlComprobante(EMPRESA).factura(c,certificado);
        var generador=org.mockito.Mockito.mock(XmlComprobante.class);
        var transporte=org.mockito.Mockito.mock(SunatSoapClient.class);
        org.mockito.Mockito.when(generador.nombreArchivo("01","F001","00000001")).thenReturn("20000000001-01-F001-1");
        org.mockito.Mockito.when(generador.factura(org.mockito.ArgumentMatchers.eq(c),org.mockito.ArgumentMatchers.any()))
                .thenReturn("<incorrecto/>".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var props=new SunatProperties("BETA","https://e-beta.sunat.gob.pe/ol-ti-itcpfegem-beta/billService","MODDATOS","MODDATOS",
                temporal.resolve("solo-prueba.p12").toString(),"test-only-changeit");
        var circuito=new CircuitoSunat(java.time.Clock.systemUTC());
        var cliente=new SunatDirectoClient(props,EMPRESA,circuito,generador,transporte);
        var resultado=cliente.emitir(c);
        assertThat(resultado.resultado()).isEqualTo(com.bomerp.facturacion.ose.integration.OseClient.Resultado.RECHAZADO);
        assertThat(resultado.codigo()).isNull();assertThat(resultado.cdr()).isNull();
        assertThat(resultado.mensaje()).startsWith("No enviado a SUNAT:");
        assertThat(circuito.permiteLlamar()).isTrue();
        org.mockito.Mockito.verifyNoInteractions(transporte);
        // Tras corregir, se envían exactamente los bytes validados con el mismo número.
        org.mockito.Mockito.when(generador.factura(org.mockito.ArgumentMatchers.eq(c),org.mockito.ArgumentMatchers.any())).thenReturn(valido);
        org.mockito.Mockito.when(transporte.sendBill("20000000001-01-F001-1",valido)).thenReturn(new SunatSoapClient.Cdr(0,"Aceptado de prueba",null,null));
        assertThat(cliente.emitir(c).exito()).isTrue();
        org.mockito.Mockito.verify(transporte).sendBill("20000000001-01-F001-1",valido);
    }

    private static void verificarFirma(org.w3c.dom.Document doc) throws Exception {
        var contexto=new DOMValidateContext(certificado.certificado().getPublicKey(),doc.getElementsByTagNameNS(XMLSignature.XMLNS,"Signature").item(0));
        contexto.setProperty("org.jcp.xml.dsig.secureValidation",false);
        assertThat(XMLSignatureFactory.getInstance("DOM").unmarshalXMLSignature(contexto).validate(contexto)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"302.00,604.00,2","350.25,555.75,2","906.00,0.00,0"})
    void pagosPreviosReducenSoloElCreditoYElPdfConservaLoEmitido(String pagado,String pendiente,int cantidad) throws Exception {
        var c=factura("SOLES","CONSTRUCCION","CREDITO");var v=c.getVenta();
        v.setFechaVenta(LocalDate.now());c.setFechaEmision(LocalDate.now());
        var producto=v.getDetalles().getFirst().getProducto();v.getDetalles().clear();
        v.agregarDetalle(new DetalleVenta(producto,4,new BigDecimal("200")));
        v.setMontoDeduccion(new BigDecimal("38"));v.setMontoDetraccionSoles(new BigDecimal("38"));
        v.pactarCuotas(java.util.List.of(
                new com.bomerp.ventas.venta.entity.CuotaCredito(LocalDate.now().plusDays(1),new BigDecimal("302")),
                new com.bomerp.ventas.venta.entity.CuotaCredito(LocalDate.now().plusMonths(1),new BigDecimal("302")),
                new com.bomerp.ventas.venta.entity.CuotaCredito(LocalDate.now().plusMonths(2),new BigDecimal("302"))));
        c.setTotal(v.calcularTotal());
        c.fijarCondicionesPago(com.bomerp.facturacion.comprobante.entity.CondicionesPagoEmision.calcular(v,new BigDecimal(pagado),LocalDate.now()));
        // Un cambio posterior de cobros o del plan comercial no reescribe la factura.
        v.getCuotas().clear();v.setTipoPago(Venta.TipoPago.CONTADO);
        byte[] xml=new XmlComprobante(EMPRESA).factura(c,certificado);
        ValidadorXmlSunat.validar("20000000001-01-F001-1",xml,new BigDecimal("944"));
        var f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);
        var doc=f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));var xp=XPathFactory.newInstance().newXPath();
        String credito="//*[local-name()='PaymentTerms'][*[local-name()='PaymentMeansID']='Credito']";
        assertThat(xp.evaluate("count(//*[local-name()='PaymentMeansID'][starts-with(text(),'Cuota')])",doc)).isEqualTo(""+cantidad);
        assertThat(new BigDecimal(xp.evaluate("//*[local-name()='LegalMonetaryTotal']/*[local-name()='PayableAmount']",doc))).isEqualByComparingTo("944");
        assertThat(xp.evaluate("//*[local-name()='PaymentTerms'][*[local-name()='ID']='Detraccion']/*[local-name()='Amount']",doc)).isEqualTo("38.00");
        if(cantidad>0)assertThat(new BigDecimal(xp.evaluate(credito+"/*[local-name()='Amount']",doc))).isEqualByComparingTo(pendiente);
        else assertThat(xp.evaluate("count("+credito+")",doc)).isEqualTo("0");
        verificarFirma(doc);
        String pdf=texto(new GeneradorPdfFacturacionService(EMPRESA).generarFacturaPdfBytes(c));
        assertThat(pdf).contains("Pago a JD registrado antes de emitir: S/ "+pagado);
        if(cantidad>0)assertThat(pdf).contains("Monto neto del crédito: S/ "+pendiente,"Cuota 001","Cuota 002").doesNotContain("Cuota 003");
        else assertThat(pdf).contains("Forma de pago: Contado").doesNotContain("Cuota 001");
    }

    @ParameterizedTest
    @CsvSource({"FACTURA,F001,01,SOLES,CONTADO","FACTURA,F001,01,DOLARES,CREDITO","BOLETA,B001,03,SOLES,CONTADO","BOLETA,B001,03,DOLARES,CREDITO"})
    void emisionConDescuentosCantidadesYCuotasMantieneXmlPdfYTotales(String tipo,String serie,String codigo,String moneda,String pago) throws Exception {
        var c=factura(moneda,"NO_SUJETO",pago);c.setTipo(Comprobante.TipoComprobante.valueOf(tipo));c.setSerie(serie);
        var v=c.getVenta();v.setFechaVenta(LocalDate.now());c.setFechaEmision(LocalDate.now());
        if(tipo.equals("BOLETA")){v.getCliente().setTipo(Cliente.TipoCliente.PERSONA_NATURAL);v.getCliente().setRuc(null);v.getCliente().setDni("45678912");c.fijarReceptor(v.getCliente());}
        var producto=v.getDetalles().getFirst().getProducto();v.getDetalles().clear();
        v.agregarDetalle(new DetalleVenta(producto,3,new BigDecimal("250.35"),new BigDecimal("10")));
        v.agregarDetalle(new DetalleVenta(producto,2,new BigDecimal("27.89"),new BigDecimal("7.5")));
        assertThat(v.calcularSubtotal()).isEqualByComparingTo("727.55");assertThat(v.calcularIgv()).isEqualByComparingTo("130.96");
        c.setTotal(v.calcularTotal());assertThat(c.getTotal()).isEqualByComparingTo("858.51");
        if(pago.equals("CREDITO"))v.pactarCuotas(java.util.List.of(
                new com.bomerp.ventas.venta.entity.CuotaCredito(LocalDate.now().plusDays(30),new BigDecimal("429.26")),
                new com.bomerp.ventas.venta.entity.CuotaCredito(LocalDate.now().plusDays(60),new BigDecimal("429.25"))));
        byte[] xml=new XmlComprobante(EMPRESA).factura(c,certificado);
        ValidadorXmlSunat.validar("20000000001-"+codigo+"-"+serie+"-1",xml,c.getTotal());
        var f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);var d=f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        var xp=XPathFactory.newInstance().newXPath();
        assertThat(xp.evaluate("count(//*[local-name()='InvoiceLine'])",d)).isEqualTo("2");
        assertThat(new BigDecimal(xp.evaluate("//*[local-name()='LegalMonetaryTotal']/*[local-name()='PayableAmount']",d))).isEqualByComparingTo("858.51");
        if(pago.equals("CREDITO"))assertThat(xp.evaluate("count(//*[local-name()='PaymentMeansID'][starts-with(text(),'Cuota')])",d)).isEqualTo("2");
        verificarFirma(d);
        assertThat(texto(new GeneradorPdfFacturacionService(EMPRESA).generarFacturaPdfBytes(c))).contains("858.51","SIN VALIDEZ TRIBUTARIA");
    }
}
