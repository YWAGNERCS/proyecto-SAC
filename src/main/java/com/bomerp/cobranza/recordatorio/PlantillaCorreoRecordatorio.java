package com.bomerp.cobranza.recordatorio;

import com.bomerp.config.empresa.EmpresaProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/** HTML compatible con clientes de correo; imágenes CID, sin recursos remotos. */
@Component
public class PlantillaCorreoRecordatorio {
    private static final Pattern CAMPO=Pattern.compile("\\{\\{([A-Za-z]+)\\}\\}");
    private final EmpresaProperties empresa;
    private final String plantilla;

    public PlantillaCorreoRecordatorio(EmpresaProperties empresa) {
        this.empresa=empresa;
        try(var in=new ClassPathResource("correo/recordatorio-cobranza.html").getInputStream()) {
            this.plantilla=new String(in.readAllBytes(),StandardCharsets.UTF_8);
        } catch(IOException e) {throw new UncheckedIOException("No se pudo cargar el diseño del recordatorio.",e);}
    }

    public String generar(RecordatorioCobranzaService.Borrador b,String mensaje) {
        boolean soloConstancia=b.pagoPendienteJD().signum()==0&&b.constanciaPendiente().signum()>0;
        String nombre=Objects.toString(empresa.razonSocial(),"JD Refrigeración S.A.C.");
        var valores=new LinkedHashMap<String,String>();
        valores.put("empresa",html(nombre));
        valores.put("titulo",soloConstancia?"Nos falta su constancia":"Recordatorio de pago");
        valores.put("introduccion",soloConstancia?"El pago directo a JD está cubierto. Solo queda completar el sustento de esta operación."
                :"Le compartimos el detalle de los pendientes de su cuenta para ayudarle a regularizarlos.");
        valores.put("preencabezado",html((soloConstancia?"Constancia por acreditar: ":"Pago pendiente a JD: ")
                +dinero(b.moneda(),soloConstancia?b.constanciaPendiente():b.pagoPendienteJD())));
        valores.put("cliente",html(b.cliente()));
        valores.put("etiquetaDocumento",b.documento()==null?"VENTA":"COMPROBANTE");
        valores.put("documento",html(b.documento()==null?"Venta #"+b.ventaId():b.documento()));
        valores.put("vencimiento",b.vencimiento()==null?"":"<br><span style=\"display:inline-block;padding-top:9px;font-size:12px;color:#617184;\">Vencimiento: "
                +b.vencimiento().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))+"</span>");
        valores.put("colorImporte",soloConstancia?"#79501c":"#173f63");
        valores.put("etiquetaImporte",soloConstancia?"CONSTANCIA POR ACREDITAR":"PAGO PENDIENTE A JD");
        valores.put("importe",html(dinero(b.moneda(),soloConstancia?b.constanciaPendiente():b.pagoPendienteJD())));
        valores.put("documentacion",documentacion(b,soloConstancia));
        valores.put("mensaje",html(mensaje).replace("\r\n","\n").replace("\r","\n").replace("\n","<br>"));
        valores.put("siguientePaso",soloConstancia?"Envíenos la constancia":"¿Ya realizó el pago?");
        valores.put("ayuda",soloConstancia?"Comparta la constancia para completar el registro. No necesita volver a pagar el importe ya cubierto."
                :"Puede compartir su comprobante o coordinar el pago con nuestro equipo por el canal habitual de atención.");
        valores.put("contacto",contacto());
        String pie=empresa.ruc()==null||empresa.ruc().isBlank()?"":"RUC "+html(empresa.ruc());
        if(empresa.direccion()!=null&&!empresa.direccion().isBlank())pie+=(pie.isEmpty()?"":"<br>")+html(empresa.direccion());
        valores.put("pieEmpresa",pie);
        // Una sola pasada: los marcadores que alguien escriba en su mensaje son texto.
        return CAMPO.matcher(plantilla).replaceAll(m->{
            String valor=valores.get(m.group(1));
            if(valor==null)throw new IllegalStateException("Campo de diseño desconocido: "+m.group(1));
            return java.util.regex.Matcher.quoteReplacement(valor);
        });
    }

    private String documentacion(RecordatorioCobranzaService.Borrador b,boolean soloConstancia) {
        if(soloConstancia)return "<p style=\"margin:12px 0 0;padding:12px 16px;background-color:#edf8f2;border:1px solid #c8e7d5;border-radius:9px;color:#246645;font-size:12px;\"><strong>Pago a JD cubierto</strong> &middot; Solo falta el documento de sustento.</p>";
        if(b.constanciaPendiente().signum()<=0)return "";
        return "<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\" style=\"margin-top:12px;background-color:#fff8eb;border:1px solid #efdcaf;border-radius:10px;\"><tr><td style=\"padding:15px 17px;font-size:12px;line-height:1.7;color:#79501c;\"><strong>Constancia por acreditar</strong><br><span style=\"font-size:20px;font-weight:bold;\">"
                +html(dinero(b.moneda(),b.constanciaPendiente()))+"</span><br>Este importe se acredita con su constancia.</td></tr></table>";
    }
    private String contacto() {
        String email=Objects.toString(empresa.correoContacto(),"").strip();
        if(!email.matches("[^\\s@<>,;\"']+@[^\\s@<>,;\"']+\\.[^\\s@<>,;\"']+")
                ||email.toLowerCase(Locale.ROOT).matches(".*\\.(test|invalid|example)$"))return "";
        return "<br><br><a href=\"mailto:"+html(email)+"\" style=\"display:inline-block;padding:12px 20px;border-radius:8px;background-color:#1e4f78;color:#ffffff;text-decoration:none;font-size:13px;font-weight:bold;\">Contactar a JD</a>";
    }
    private static String dinero(String moneda,BigDecimal importe) {
        return ("DOLARES".equals(moneda)?"US$ ":"S/ ")+String.format(Locale.US,"%,.2f",importe);
    }
    private static String html(String texto){return HtmlUtils.htmlEscape(Objects.toString(texto,""),"UTF-8");}
}
