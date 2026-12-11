package com.bomerp.proformas;

import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.config.empresa.EmpresaProperties;
import com.bomerp.proformas.itemproforma.entity.ItemProforma;
import com.bomerp.proformas.pdf.service.GeneradorPdfService;
import com.bomerp.proformas.proforma.dto.DatosCotizacionDTO;
import com.bomerp.proformas.proforma.dto.ProformaResponseDTO;
import com.bomerp.proformas.proforma.entity.Proforma;
import com.bomerp.proformas.proformarequest.entity.ProformaRequest;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.nio.file.*;
import static org.assertj.core.api.Assertions.*;

class ProformaDatosCotizacionTest {
    DatosCotizacionDTO datos(String imagen) {
        return new DatosCotizacionDTO("Responsable de compras","Oficinas - mantenimiento preventivo",
                "Limpieza, revisión eléctrica y pruebas de funcionamiento.","No incluye cambio de piezas; se cotiza por separado.",
                "Inmediata","1 día","Según el alcance acordado.","Responsable de demostración","Área comercial",imagen,false);
    }
    Proforma ejemplo(String imagen) {
        var cliente=new Cliente();cliente.setNombreORazonSocial("CLIENTE DE DEMOSTRACIÓN");cliente.setRuc("20000000001");
        var p=new Proforma();p.setId(1L);p.setCliente(cliente);p.setMoneda(Proforma.Moneda.SOLES);p.setFechaVencimiento(p.getFechaEmision().plusDays(5));
        p.setCotizacion(datos(imagen).aEntidad());p.setCondicionesPago("60 % de adelanto y 40 % al terminar el servicio.");
        var producto=new Producto();producto.setSector(Producto.Sector.SERVICIO);producto.setNombre("Mantenimiento preventivo de aire acondicionado");producto.setDescripcion("Descripción del catálogo");
        for(String ambiente:java.util.List.of("Oficina 1","Oficina 2")) {
            var item=new ItemProforma(producto,3,new BigDecimal("260"));item.setNombreCotizado(producto.getNombre());
            item.setAmbiente(ambiente);item.setUnidadMedida("Unid.");item.setDescripcionAmpliada("Equipo tipo split pared.");p.agregarItem(item);
        }
        producto.setNombre("Nombre cambiado en catálogo");producto.setDescripcion("Descripción cambiada en catálogo");
        return p;
    }
    @Test void pdfConservaAmbientesCondicionesYFirmaSinCambiarImportes() throws Exception {
        var p=ejemplo(null);byte[] pdf=pdf(p);
        try(var r=new PdfReader(pdf)) {
            assertThat(r.getNumberOfPages()).as("La cotización completa debe caber en una hoja").isEqualTo(1);
            var texto=new StringBuilder();var extractor=new PdfTextExtractor(r);
            for(int i=1;i<=r.getNumberOfPages();i++)texto.append(extractor.getTextFromPage(i));
            assertThat(texto.toString()).contains("COTIZACIÓN COMERCIAL","Nº de Cotización:","Oficina 1","Oficina 2","Unid.","Equipo tipo split pared.","1560.00","1840.80",
                    "Atención","Referencia / proyecto","No incluye","60 % de adelanto","Responsable de demostración","Área comercial")
                    .doesNotContain("PROFORMA","Proforma","proforma","Nombre cambiado","Descripción cambiada","null");
            assertThat(extractor.getTextFromPage(r.getNumberOfPages())).contains("Responsable de demostración","Área comercial");
        }
        assertThat(ProformaResponseDTO.desdeEntidad(p).items().getFirst().productoNombre()).contains("Mantenimiento preventivo");
        Files.write(Path.of("target/proforma-completa-prueba.pdf"),pdf);
    }
    @Test void firmaEsOpcionalYLaImagenNoSeExponeEnLosListados() throws Exception {
        var imagen=new java.awt.image.BufferedImage(220,50,java.awt.image.BufferedImage.TYPE_INT_RGB);
        var g=imagen.createGraphics();g.setColor(java.awt.Color.WHITE);g.fillRect(0,0,220,50);g.setColor(java.awt.Color.BLACK);
        g.drawString("FIRMA DE PRUEBA",20,25);g.dispose();var out=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(imagen,"png",out);
        var p=ejemplo("data:image/png;base64,"+java.util.Base64.getEncoder().encodeToString(out.toByteArray()));
        assertThat(ProformaResponseDTO.desdeEntidad(p).cotizacion().tieneFirma()).isTrue();
        assertThat(ProformaResponseDTO.desdeEntidad(p).cotizacion().firmaImagen()).isNull();
        byte[] conFirma=pdf(p);
        try(var r=new PdfReader(conFirma)) { assertThat(r.getNumberOfPages()).isEqualTo(1); }
        Files.write(Path.of("target/proforma-firma-prueba.pdf"),conFirma);
        assertThatThrownBy(()->datos("data:image/svg+xml;base64,PHN2Zz4=").aEntidad()).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->datos("data:image/png;base64,bm8tZXMtdW5hLWltYWdlbg==").aEntidad()).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void validaLongitudesYAdmiteLosCamposOpcionalesAusentes() {
        try(var fabrica=Validation.buildDefaultValidatorFactory()) {
            var validador=fabrica.getValidator();
            var anterior=new ProformaRequest.CrearProformaDTO(1L,Proforma.Moneda.SOLES,15,
                    java.util.List.of(new ProformaRequest.ItemDTO(1L,1,null)),null);
            assertThat(validador.validate(anterior)).isEmpty();
            var item=new ProformaRequest.ItemDTO(1L,1,null,null,null,"a".repeat(81),null,null);
            assertThat(validador.validate(item)).anyMatch(v->v.getPropertyPath().toString().equals("ambiente"));
        }
    }
    @Test void incluyeCuentasBancariasYFirmaEnLaMismaHoja() throws Exception {
        var empresa=new EmpresaProperties("JD Refrigeración S.A.C.","20521632268","Breña, Lima","DETRACCIONES-PRUEBA",
                null,null,null,"BCP-PRUEBA","CCI-PRUEBA","NACION-PRUEBA");
        byte[] pdf=new GeneradorPdfService(empresa).generarProformaPdf(ejemplo(null));
        try(var r=new PdfReader(pdf)) {
            assertThat(r.getNumberOfPages()).isEqualTo(1);
            assertThat(new PdfTextExtractor(r).getTextFromPage(1)).contains("BCP-PRUEBA","CCI-PRUEBA","NACION-PRUEBA","DETRACCIONES-PRUEBA","Responsable de demostración");
        }
        Files.write(Path.of("target/proforma-una-hoja-cuentas.pdf"),pdf);
    }
    private byte[] pdf(Proforma p) {
        return new GeneradorPdfService(new EmpresaProperties("JD Refrigeración S.A.C.","20521632268","Breña, Lima",null)).generarProformaPdf(p);
    }
}
