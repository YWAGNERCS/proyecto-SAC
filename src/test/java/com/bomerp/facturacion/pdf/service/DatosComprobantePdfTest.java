package com.bomerp.facturacion.pdf.service;

import com.bomerp.config.empresa.EmpresaProperties;
import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.facturacion.notacredito.entity.NotaCredito;
import com.bomerp.facturacion.notacredito.entity.LineaNotaCredito;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.venta.entity.CuotaCredito;
import com.bomerp.ventas.detalleventa.entity.DetalleVenta;
import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.clientes.general.integration.Cliente;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.LocalDate;
import static org.assertj.core.api.Assertions.*;

class DatosComprobantePdfTest {
    final EmpresaProperties empresa=new EmpresaProperties("JD REFRIGERACIÓN S.A.C.","20521632268",
            "Jr. Jorge Chávez N° 184 / 206, Urb. Chacra Colorada, Breña, Lima","00-000-000000");
    Comprobante factura() {
        var cliente=new Cliente();cliente.setNombreORazonSocial("EMPRESA DE DEMOSTRACIÓN S.A.C.");cliente.setRuc("20000000001");
        cliente.setDireccion("Av. de demostración 123, oficina 604, Miraflores, Lima");
        var venta=new Venta();venta.setCliente(cliente);venta.setMoneda(Venta.Moneda.SOLES);venta.setTipoPago(Venta.TipoPago.CREDITO);
        venta.setFechaVenta(LocalDate.of(2026,12,3));venta.setDiasCredito(90);
        var p=new Producto();p.setNombre("Mantenimiento preventivo de equipos de aire acondicionado");
        venta.agregarDetalle(new DetalleVenta(p,1,new BigDecimal("2500")));
        venta.setTipoDeduccion(Venta.TipoDeduccion.DETRACCION);venta.setPorcentajeDeduccion(new BigDecimal("12"));
        venta.setMontoDeduccion(new BigDecimal("354"));venta.setCodigoDetraccion("020");
        venta.pactarCuotas(java.util.List.of(new CuotaCredito(LocalDate.of(2027,1,2),new BigDecimal("865.33")),
                new CuotaCredito(LocalDate.of(2027,2,1),new BigDecimal("865.33")),new CuotaCredito(LocalDate.of(2027,3,3),new BigDecimal("865.34"))));
        var c=new Comprobante();c.setVenta(venta);c.fijarReceptor(cliente);c.setTipo(Comprobante.TipoComprobante.FACTURA);
        c.setSerie("F001");c.setNumero("00000001");c.setFechaEmision(LocalDate.of(2026,12,3));c.setTotal(new BigDecimal("2950"));
        c.registrarAmbiente(Comprobante.AmbienteEmision.BETA);c.setEstadoSunat(Comprobante.EstadoSunat.ACEPTADO);
        return c;
    }
    @Test void conservaCreditoDetraccionYReceptorOriginalSinConfundirloConLosCobros() throws Exception {
        var c=factura();c.getVenta().getCliente().setNombreORazonSocial("Nombre modificado después");
        byte[] pdf=new GeneradorPdfFacturacionService(empresa).generarFacturaPdfBytes(c);
        String texto=texto(pdf);
        assertThat(texto).contains("EMPRESA DE DEMOSTRACIÓN", "Cuota 003", "865.34", "354.00", "2596.00",
                "Banco de la Nación", "DETRACCIÓN", "DOS MIL NOVECIENTOS CINCUENTA CON 00/100 SOLES", "BETA")
                .doesNotContain("Nombre modificado después");
        guardar("factura_credito_detraccion.pdf",pdf);
    }
    @Test void notaParcialSoloIncluyeLoDevueltoConLaMonedaYReferenciaOriginal() throws Exception {
        var c=factura();var n=new NotaCredito();n.setComprobanteReferencia(c);n.setSerie("FC01");n.setNumero("00000001");
        n.setFechaEmision(LocalDate.of(2026,12,3));n.setCodigoMotivo("07");n.setMotivo("Devolución parcial solicitada por el cliente");
        var linea=new LineaNotaCredito();linea.setDescripcion("Material devuelto");linea.setCantidad(1);linea.setBase(new BigDecimal("13.00"));n.getLineas().add(linea);
        n.setTotal(new BigDecimal("15.34"));n.setAmbienteEmision(Comprobante.AmbienteEmision.BETA);
        byte[] pdf=new NotaCreditoPdfService(null,empresa).generar(n);
        assertThat(texto(pdf)).contains("F001-00000001","Material devuelto","15.34","2.34","SOLES (PEN)","QUINCE CON 34/100 SOLES")
                .doesNotContain("Mantenimiento preventivo");
        guardar("nota_credito_parcial.pdf",pdf);
    }
    @Test void importesEnLetrasRedondeanCentavosYFuncionanEnAmbasMonedas() {
        assertThat(DatosComprobantePdf.importeEnLetras(new BigDecimal("165.45"),Venta.Moneda.DOLARES)).isEqualTo("CIENTO SESENTA Y CINCO CON 45/100 DÓLARES AMERICANOS");
        assertThat(DatosComprobantePdf.importeEnLetras(new BigDecimal("21.995"),Venta.Moneda.SOLES)).isEqualTo("VEINTIDÓS CON 00/100 SOLES");
        assertThat(DatosComprobantePdf.importeEnLetras(new BigDecimal("31001.01"),Venta.Moneda.SOLES)).startsWith("TREINTA Y UN MIL UN CON 01/100");
    }
    @Test void facturaEnDolaresMantieneDescuentoMonedaYTipoDeCambio() throws Exception {
        var c=factura();var v=c.getVenta();v.getDetalles().clear();v.setMoneda(Venta.Moneda.DOLARES);
        v.setTipoPago(Venta.TipoPago.CONTADO);v.setTipoDeduccion(Venta.TipoDeduccion.NINGUNA);v.setTipoCambio(new BigDecimal("3.454"));
        var p=new Producto();p.setNombre("Aislamiento térmico por metro");
        var material=new DetalleVenta(p,5,new BigDecimal("3.76"));material.setDescuentoPorcentaje(new BigDecimal("1"));v.agregarDetalle(material);
        var servicio=new Producto();servicio.setNombre("Servicio de instalación de aire acondicionado");v.agregarDetalle(new DetalleVenta(servicio,1,new BigDecimal("121.60")));
        c.setTotal(v.calcularTotal());
        byte[] pdf=new GeneradorPdfFacturacionService(empresa).generarFacturaPdfBytes(c);
        assertThat(texto(pdf)).contains("DÓLARES (USD)","3.454","165.45","25.24","1 %","CIENTO SESENTA Y CINCO CON 45/100 DÓLARES AMERICANOS");
        guardar("factura_dolares.pdf",pdf);
    }
    @Test void resumenPerteneceAlDocumentoYNoAOtraReferenciaDeLaFirma() throws Exception {
        String xml="<r xmlns:ds='http://www.w3.org/2000/09/xmldsig#'><ds:Reference URI='#properties'><ds:DigestValue>NO</ds:DigestValue></ds:Reference><ds:Reference URI=''><ds:DigestValue> YWJjZA== </ds:DigestValue></ds:Reference></r>";
        assertThat(DatosComprobantePdf.resumen(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8))).isEqualTo("YWJjZA==");
        assertThat(DatosComprobantePdf.resumen(null)).isNull();
    }
    @Test void documentoFirmadoImprimeQrYResumenSinAlterarSusImportes() throws Exception {
        var c=factura();c.getEnvio().setXmlFirmado(("<r xmlns:ds='http://www.w3.org/2000/09/xmldsig#'><ds:Reference URI=''><ds:DigestValue>YWJjZA==</ds:DigestValue></ds:Reference></r>").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        byte[] pdf=new GeneradorPdfFacturacionService(empresa).generarFacturaPdfBytes(c);
        assertThat(texto(pdf)).contains("Valor resumen: YWJjZA==","2950.00").doesNotContain("XML firmado no disponible");
        guardar("factura_qr_prueba.pdf",pdf);
    }
    private String texto(byte[] bytes) throws Exception {
        try(var r=new PdfReader(bytes)) {
            StringBuilder texto=new StringBuilder();var lector=new PdfTextExtractor(r);
            for(int i=1;i<=r.getNumberOfPages();i++)texto.append(lector.getTextFromPage(i));
            assertThat(r.getNumberOfPages()).isEqualTo(1);
            return texto.toString().replaceAll("\\s+"," ");
        }
    }
    private void guardar(String nombre,byte[] bytes) throws Exception {
        Files.createDirectories(Path.of("target/comprobantes-modelo"));Files.write(Path.of("target/comprobantes-modelo",nombre),bytes);
    }
}
