package com.bomerp.cobranza.recordatorio;

import com.bomerp.config.empresa.EmpresaProperties;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import static org.assertj.core.api.Assertions.assertThat;

class PlantillaCorreoRecordatorioTest {
    private static PlantillaCorreoRecordatorio plantilla(String contacto) {
        return new PlantillaCorreoRecordatorio(new EmpresaProperties("JD Refrigeración S.A.C.","20521632268",
                "Lima, Perú",null,null,contacto,null));
    }
    private static RecordatorioCobranzaService.Borrador borrador(String moneda,String pago,String constancia) {
        return new RecordatorioCobranzaService.Borrador(35L,"Empresa Ejemplo Norte S.A.C.",moneda,new BigDecimal(pago),
                new BigDecimal(constancia),"","cliente@example.com","Recordatorio","Mensaje","a".repeat(64),
                "F001-00000035",LocalDate.of(2026,12,10));
    }
    @Test void distingueDineroYConstanciaYConservaElTextoRevisado() {
        String html=plantilla("").generar(borrador("SOLES","1360","106"),"Hola.\nEste mensaje fue revisado por Lucy.");
        assertThat(html).contains("S/ 1,360.00","S/ 106.00","Saldo pendiente de pago a JD","Constancia por acreditar",
                "F001-00000035","10/12/2026","Hola.<br>Este mensaje fue revisado por Lucy.","cid:logo");
        assertThat(html).doesNotContain("href=\"mailto:","{{titulo}}");
    }
    @Test void noPidePagarNuevamenteSiSoloFaltaLaConstancia() {
        String html=plantilla("").generar(borrador("SOLES","0","194"),"Solo falta su constancia.");
        assertThat(html).contains("Solicitud de constancia","Constancia por acreditar","Saldo pendiente de pago a JD","S/ 0.00","S/ 194.00","Pago a JD cubierto",
                "No necesita volver a pagar el importe ya cubierto.");
        assertThat(html).doesNotContain("¿Ya realizó el pago?");
    }
    @Test void escapaTextoYNoInterpretaMarcadoresDelUsuario() {
        var base=borrador("SOLES","100","0");
        var b=new RecordatorioCobranzaService.Borrador(base.ventaId(),"<img src=x onerror=alert(1)>",base.moneda(),
                base.pagoPendienteJD(),base.constanciaPendiente(),"","","","",base.revision(),base.documento(),null);
        String html=plantilla("").generar(b,"<script>alert(1)</script> {{empresa}} & {{contacto}}");
        assertThat(html).doesNotContain("<script>","<img src=x");
        assertThat(html).contains("&lt;script&gt;","&lt;img","{{empresa}} &amp; {{contacto}}");
    }
    @Test void permiteContactoSoloSiEsUnaDireccionOficialValida() {
        var b=borrador("SOLES","100","0");
        assertThat(plantilla("cobranza@example.com").generar(b,"Hola")).contains("href=\"mailto:cobranza@example.com\"","Contacto:");
        for(String invalido:new String[]{"","prueba@empresa.test","x\" onclick=\"alert(1)@example.com"}) {
            assertThat(plantilla(invalido).generar(b,"Hola")).doesNotContain("href=\"mailto:","onclick=");
        }
    }
    @Test void identificaDolaresYSinConstanciaNoAgregaDocumentacionPendiente() {
        String html=plantilla("").generar(borrador("DOLARES","590","0"),"Mensaje");
        assertThat(html).contains("US$ 590.00").doesNotContain("Constancia por acreditar","S/ 590.00");
    }
    @Test void elMensajeIncluyeElLogoDentroDelCorreoSinDescargasExternas() throws Exception {
        try(var smtp=new com.bomerp.notificaciones.notificacion.service.ServidorSmtpDePrueba()) {
            var sender=new org.springframework.mail.javamail.JavaMailSenderImpl();
            sender.setHost("127.0.0.1");sender.setPort(smtp.puerto());
            sender.getJavaMailProperties().put("mail.smtp.connectiontimeout","2000");
            sender.getJavaMailProperties().put("mail.smtp.timeout","2000");
            var notificador=new com.bomerp.notificaciones.notificacion.service.NotificadorCorreoReal(sender);
            org.springframework.test.util.ReflectionTestUtils.setField(notificador,"remitente","oficina@prueba.test");
            notificador.enviarConAdjuntos(new com.bomerp.notificaciones.notificacion.service.NotificadorCorreo.MensajeCorreo(
                    "cliente@prueba.test","Vista de prueba",plantilla("").generar(borrador("SOLES","1360","0"),"Mensaje revisado"),
                    java.util.List.of(),"<vista-local@prueba.test>"));
            assertThat(smtp.mensajes()).hasSize(1);
            assertThat(smtp.mensajes().getFirst()).contains("Content-ID: <logo>","image/png").doesNotContain("Content-ID: <whatsapp>");
        }
    }

    /** Vista local del HTML real, con logo embebido para verla sin enviar correo. */
    public static void main(String[] args) throws Exception {
        Path carpeta=Path.of(args[0]);Files.createDirectories(carpeta);
        byte[] logo;
        try(var in=PlantillaCorreoRecordatorioTest.class.getResourceAsStream("/static/images/logo.png")){logo=in.readAllBytes();}
        String cid="data:image/png;base64,"+Base64.getEncoder().encodeToString(logo);
        String mensaje="Hola, Empresa Ejemplo Norte S.A.C.\n\nLe saludamos de JD Refrigeración. Le compartimos el detalle del pago pendiente de su comprobante.\n\nSi ya realizó el pago, por favor envíenos el comprobante para actualizar su cuenta. Gracias por su atención.";
        Files.writeString(carpeta.resolve("recordatorio-pago.html"),plantilla("").generar(borrador("SOLES","1360","106"),mensaje).replace("cid:logo",cid),StandardCharsets.UTF_8);
        Files.writeString(carpeta.resolve("recordatorio-constancia.html"),plantilla("").generar(borrador("SOLES","0","194"),"El pago directo a JD está cubierto. Solo falta acreditar la constancia de detracción por S/ 194.00. Por favor, envíenos la constancia para completar el registro. Gracias.").replace("cid:logo",cid),StandardCharsets.UTF_8);
        System.out.println("Vistas con datos ficticios generadas; no se enviaron mensajes.");
    }
}
