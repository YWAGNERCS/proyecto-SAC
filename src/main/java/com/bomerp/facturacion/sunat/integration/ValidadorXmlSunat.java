package com.bomerp.facturacion.sunat.integration;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.ls.DOMImplementationLS;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.crypto.dsig.XMLSignature;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMValidateContext;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.cert.CertificateFactory;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;

/** Validación local del subconjunto emitido por JD: UBL 2.1, IGV 18 %, factura/boleta y nota de crédito.
 * No reemplaza las reglas tributarias, padrones ni la respuesta de SUNAT. Nunca modifica el XML firmado. */
final class ValidadorXmlSunat {
    private static final String CBC = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";
    private static final String CAC = "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2";
    private static final String RECURSOS = "/sunat/ubl21/";
    private static final Pattern ARCHIVO = Pattern.compile("([0-9]{11})-(01|03|07)-([A-Z0-9]{4})-([0-9]{1,8})");
    private static final BigDecimal CERO = BigDecimal.ZERO;

    static class XmlInvalido extends RuntimeException {
        XmlInvalido(String motivo) { super("No enviado a SUNAT: " + motivo); }
    }

    /** Se compilán una vez; cada llamada usa su propio Validator (Schema sí permite concurrencia). */
    private static final class Esquemas {
        static final Schema FACTURA = esquema("UBL-Invoice-2.1.xsd");
        static final Schema NOTA = esquema("UBL-CreditNote-2.1.xsd");
    }

    static void validar(String nombre, byte[] xml, BigDecimal totalEsperado) {
        try {
            var archivo = ARCHIVO.matcher(nombre);
            exigir(archivo.matches(), "el nombre del archivo no identifica un comprobante válido.");
            exigir(xml != null && xml.length > 0 && xml.length <= 10_000_000, "el XML está vacío o supera el tamaño permitido.");
            var fabrica = fabrica();
            var doc = fabrica.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
            var raiz = doc.getDocumentElement();
            boolean nota = "07".equals(archivo.group(2));
            String tipo = nota ? "CreditNote" : "Invoice";
            exigir(tipo.equals(raiz.getLocalName()) && ("urn:oasis:names:specification:ubl:schema:xsd:" + tipo + "-2").equals(raiz.getNamespaceURI()),
                    "el tipo de XML no coincide con el nombre del archivo.");
            var validador = (nota ? Esquemas.NOTA : Esquemas.FACTURA).newValidator();
            validador.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            validador.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            try { validador.validate(new DOMSource(doc)); }
            catch (SAXException e) { throw new XmlInvalido("el XML no cumple la estructura UBL 2.1: " + abreviar(e.getMessage())); }

            exigir("2.1".equals(texto(raiz, CBC, "UBLVersionID")), "la versión UBL debe ser 2.1.");
            exigir("2.0".equals(texto(raiz, CBC, "CustomizationID")), "la personalización SUNAT debe ser 2.0.");
            exigir((archivo.group(3) + "-" + Integer.parseInt(archivo.group(4))).equals(texto(raiz, CBC, "ID")),
                    "la serie y el número del XML no coinciden con el archivo.");
            LocalDate fecha = LocalDate.parse(texto(raiz, CBC, "IssueDate"));
            String moneda = texto(raiz, CBC, "DocumentCurrencyCode");
            exigir(List.of("PEN", "USD").contains(moneda), "la moneda debe ser PEN o USD.");
            var proveedor = unico(raiz, CAC, "AccountingSupplierParty");
            exigir(archivo.group(1).equals(identificacion(proveedor)), "el RUC emisor no coincide con el archivo.");
            var receptor = unico(raiz, CAC, "AccountingCustomerParty");
            if (!nota) {
                exigir(archivo.group(2).equals(texto(raiz, CBC, "InvoiceTypeCode")), "el tipo de comprobante no coincide con el archivo.");
                if ("01".equals(archivo.group(2))) {
                    var id = unico(unico(unico(receptor, CAC, "Party"), CAC, "PartyIdentification"), CBC, "ID");
                    exigir("6".equals(id.getAttribute("schemeID")) && id.getTextContent().matches("[0-9]{11}"),
                            "la factura requiere un RUC de cliente de 11 dígitos.");
                }
            } else {
                exigir(!texto(unico(raiz, CAC, "BillingReference"), CAC, "InvoiceDocumentReference").isBlank(), "falta el comprobante que modifica la nota.");
            }
            var total = unico(raiz, CAC, "LegalMonetaryTotal");
            BigDecimal base = importe(total, "LineExtensionAmount", moneda);
            BigDecimal impuestos = importe(unico(raiz, CAC, "TaxTotal"), "TaxAmount", moneda);
            BigDecimal conImpuestos = importe(total, "TaxInclusiveAmount", moneda);
            BigDecimal pagar = importe(total, "PayableAmount", moneda);
            iguales(base.add(impuestos), conImpuestos, "el subtotal más IGV no coincide con el total del XML.");
            iguales(conImpuestos, pagar, "el importe a pagar no coincide con el total del XML.");
            iguales(totalEsperado, pagar, "el total del XML no coincide con el comprobante guardado.");
            BigDecimal sumaBase = CERO;
            var lineas = hijos(raiz, CAC, nota ? "CreditNoteLine" : "InvoiceLine");
            exigir(!lineas.isEmpty(), "el comprobante no tiene productos o servicios.");
            for (var linea : lineas) {
                exigir(new BigDecimal(texto(linea, CBC, nota ? "CreditedQuantity" : "InvoicedQuantity")).signum() > 0,
                        "la cantidad de cada producto debe ser mayor que cero.");
                exigir(!texto(unico(linea, CAC, "Item"), CBC, "Description").isBlank(), "falta la descripción de un producto o servicio.");
                sumaBase = sumaBase.add(importe(linea, "LineExtensionAmount", moneda));
            }
            iguales(sumaBase, base, "la suma de los productos no coincide con el subtotal.");
            // El emisor actual solo soporta operaciones gravadas con IGV 18 %. No se aplica a notas
            // parciales: estas conservan los céntimos asignados desde el comprobante original.
            if (!nota) iguales(base.multiply(new BigDecimal("0.18")).setScale(2, RoundingMode.HALF_UP), impuestos,
                    "el IGV no coincide con el 18 % del subtotal.");
            cuotas(raiz, moneda, pagar, fecha);
            verificarFirma(doc);
        } catch (XmlInvalido e) { throw e; }
        catch (Exception e) { throw new XmlInvalido("no se pudo validar el XML: " + abreviar(e.getMessage())); }
    }

    private static void cuotas(Element raiz, String moneda, BigDecimal total, LocalDate emision) {
        BigDecimal credito = null, cuotas = CERO;
        int cantidad = 0;
        for (var termino : hijos(raiz, CAC, "PaymentTerms")) {
            String id = texto(termino, CBC, "ID");
            String medio = texto(termino, CBC, "PaymentMeansID");
            if ("Detraccion".equals(id)) {
                exigir(java.util.Arrays.stream(com.bomerp.catalogo.producto.entity.ClasificacionDetraccion.values())
                        .anyMatch(c -> medio.equals(c.codigo())), "el código de detracción no está soportado.");
                BigDecimal monto = importe(termino, "Amount", "PEN");
                BigDecimal tasa = new BigDecimal(texto(termino, CBC, "PaymentPercent"));
                exigir(monto.signum() > 0 && tasa.signum() > 0 && tasa.compareTo(new BigDecimal("100")) <= 0,
                        "revise el monto y porcentaje de detracción.");
                var pagos = hijos(raiz, CAC, "PaymentMeans");
                exigir(pagos.stream().anyMatch(p -> !texto(unico(p, CAC, "PayeeFinancialAccount"), CBC, "ID").isBlank()),
                        "falta la cuenta de detracciones del Banco de la Nación.");
            }
            if (!"FormaPago".equals(id)) continue;
            if ("Credito".equals(medio)) {
                exigir(credito == null, "el XML repite el importe a crédito.");
                credito = importe(termino, "Amount", moneda);
            } else if (medio.startsWith("Cuota")) {
                cantidad++;
                exigir(medio.equals("Cuota%03d".formatted(cantidad)), "las cuotas deben tener numeración consecutiva.");
                BigDecimal cuota = importe(termino, "Amount", moneda);
                exigir(cuota.signum() > 0, "cada cuota debe tener un importe mayor que cero.");
                exigir(!LocalDate.parse(texto(termino, CBC, "PaymentDueDate")).isBefore(emision), "una cuota vence antes de la emisión.");
                cuotas = cuotas.add(cuota);
            }
        }
        if (credito != null) {
            exigir(credito.signum() > 0 && credito.compareTo(total) <= 0 && cantidad > 0, "revise el importe a crédito y sus cuotas.");
            iguales(credito, cuotas, "las cuotas no suman el importe a crédito.");
        } else exigir(cantidad == 0, "hay cuotas sin una forma de pago a crédito.");
    }

    private static void verificarFirma(Document doc) throws Exception {
        var firmas = doc.getElementsByTagNameNS(XMLSignature.XMLNS, "Signature");
        exigir(firmas.getLength() == 1, "falta una firma digital única.");
        var firma = (Element) firmas.item(0);
        var certificados = firma.getElementsByTagNameNS(XMLSignature.XMLNS, "X509Certificate");
        exigir(certificados.getLength() == 1, "falta un certificado digital único en la firma.");
        var cert = CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(
                Base64.getMimeDecoder().decode(certificados.item(0).getTextContent())));
        var contexto = new DOMValidateContext(cert.getPublicKey(), firma);
        // xbuilder 5 firma con RSA-SHA1, admitido por el circuito existente. Limitar la excepción
        // a esta verificación, con referencia enveloped única al documento completo y sin URI externa.
        contexto.setProperty("org.jcp.xml.dsig.secureValidation", false);
        var firmaXml = XMLSignatureFactory.getInstance("DOM").unmarshalXMLSignature(contexto);
        var referencias = firmaXml.getSignedInfo().getReferences();
        exigir(referencias.size() == 1 && "".equals(referencias.get(0).getURI()), "la firma debe cubrir el documento completo sin referencias externas.");
        var transformaciones = referencias.get(0).getTransforms();
        exigir(transformaciones.size() == 1 && javax.xml.crypto.dsig.Transform.ENVELOPED.equals(transformaciones.get(0).getAlgorithm()),
                "la firma contiene transformaciones no permitidas.");
        exigir(firmaXml.validate(contexto), "la firma digital no es válida o el XML fue alterado.");
    }

    private static Schema esquema(String nombre) {
        try {
            var f = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            f.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            f.setResourceResolver((tipo, ns, publico, sistema, base) -> {
                // Solo imports empaquetados, sin acceso a red ni rutas del sistema de archivos.
                String archivo = sistema.substring(sistema.lastIndexOf('/') + 1);
                var stream = ValidadorXmlSunat.class.getResourceAsStream(RECURSOS + "common/" + archivo);
                if (stream == null) throw new IllegalStateException("Esquema local no disponible: " + archivo);
                try {
                    var dom = fabrica().newDocumentBuilder().getDOMImplementation();
                    var input = ((DOMImplementationLS) dom.getFeature("LS", "3.0")).createLSInput();
                    input.setByteStream(stream); input.setSystemId("classpath:" + RECURSOS + "common/" + archivo);
                    return input;
                } catch (Exception e) { throw new IllegalStateException("No se pudo resolver el esquema local", e); }
            });
            try (var entrada = ValidadorXmlSunat.class.getResourceAsStream(RECURSOS + "maindoc/" + nombre)) {
                if (entrada == null) throw new IllegalStateException("Falta el esquema " + nombre);
                var fuente = new StreamSource(entrada); fuente.setSystemId("classpath:" + RECURSOS + "maindoc/" + nombre);
                return f.newSchema(fuente);
            }
        } catch (Exception e) { throw new IllegalStateException("No se pudieron cargar los esquemas UBL locales", e); }
    }

    private static DocumentBuilderFactory fabrica() throws Exception {
        var f = DocumentBuilderFactory.newInstance(); f.setNamespaceAware(true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, ""); f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        return f;
    }
    private static List<Element> hijos(Element p, String ns, String nombre) {
        return java.util.stream.IntStream.range(0, p.getChildNodes().getLength()).mapToObj(p.getChildNodes()::item)
                .filter(n -> n instanceof Element && ns.equals(n.getNamespaceURI()) && nombre.equals(n.getLocalName())).map(n -> (Element) n).toList();
    }
    private static Element unico(Element p, String ns, String nombre) {
        var n = hijos(p, ns, nombre); exigir(n.size() == 1, "falta un campo único: " + nombre + "."); return n.get(0);
    }
    private static String texto(Element p, String ns, String nombre) { return unico(p, ns, nombre).getTextContent().trim(); }
    private static String identificacion(Element p) { return texto(unico(unico(p, CAC, "Party"), CAC, "PartyIdentification"), CBC, "ID"); }
    private static BigDecimal importe(Element p, String nombre, String moneda) {
        var e = unico(p, CBC, nombre); exigir(moneda.equals(e.getAttribute("currencyID")), "moneda incorrecta en " + nombre + ".");
        var valor = new BigDecimal(e.getTextContent().trim());
        exigir(valor.signum() >= 0 && valor.stripTrailingZeros().scale() <= 2, "importe inválido en " + nombre + "."); return valor;
    }
    private static void iguales(BigDecimal a, BigDecimal b, String error) { exigir(a != null && a.compareTo(b) == 0, error); }
    private static void exigir(boolean condicion, String mensaje) { if (!condicion) throw new XmlInvalido(mensaje); }
    private static String abreviar(String s) { return s == null ? "estructura o datos no válidos" : s.substring(0, Math.min(s.length(), 350)); }
}
