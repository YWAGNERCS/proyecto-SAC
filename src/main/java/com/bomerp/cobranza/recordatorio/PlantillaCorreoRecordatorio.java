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
        valores.put("titulo",soloConstancia?"Solicitud de constancia":"Recordatorio de pago");
        valores.put("introduccion",soloConstancia?"El pago a JD se encuentra cubierto. Está pendiente la constancia correspondiente a esta operación."
                :"Detalle de los importes pendientes registrados para la siguiente operación.");
        valores.put("preencabezado",html((soloConstancia?"Constancia por acreditar: ":"Pago pendiente a JD: ")
                +dinero(b.moneda(),soloConstancia?b.constanciaPendiente():b.pagoPendienteJD())));
        valores.put("cliente",html(b.cliente()));
        valores.put("etiquetaDocumento",b.documento()==null?"Venta":"Comprobante");
        valores.put("documento",html(b.documento()==null?"Venta #"+b.ventaId():b.documento()));
        valores.put("vencimiento",b.vencimiento()==null?"":"<tr><th scope=\"row\" align=\"left\" valign=\"top\" style=\"padding:4px 12px 4px 0;font-weight:400;color:#686868;\">Vencimiento</th><td style=\"padding:4px 0;\">"
                +b.vencimiento().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))+"</td></tr>");
        valores.put("etiquetaImporte","Saldo pendiente de pago a JD");
        valores.put("importe",html(dinero(b.moneda(),b.pagoPendienteJD())));
        valores.put("documentacion",documentacion(b));
        valores.put("aclaracion",soloConstancia?"<p style=\"margin:12px 0 0;font-size:12px;line-height:1.6;color:#686868;\">Pago a JD cubierto. No necesita volver a pagar el importe ya cubierto.</p>":"");
        valores.put("mensaje",html(mensaje).replace("\r\n","\n").replace("\r","\n").replace("\n","<br>"));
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

    private String documentacion(RecordatorioCobranzaService.Borrador b) {
        if(b.constanciaPendiente().signum()<=0)return "";
        return "<tr><td style=\"padding:12px;border-bottom:1px solid #dedede;\">Constancia por acreditar<br><span style=\"font-size:12px;color:#686868;\">Se registra por separado del pago a JD.</span></td>"
                +"<td align=\"right\" valign=\"top\" style=\"padding:12px;border-bottom:1px solid #dedede;font-weight:600;white-space:nowrap;\">"
                +html(dinero(b.moneda(),b.constanciaPendiente()))+"</td></tr>";
    }
    private String contacto() {
        String email=Objects.toString(empresa.correoContacto(),"").strip();
        if(!email.matches("[^\\s@<>,;\"']+@[^\\s@<>,;\"']+\\.[^\\s@<>,;\"']+")
                ||email.toLowerCase(Locale.ROOT).matches(".*\\.(test|invalid|example)$"))return "";
        return "<br>Contacto: <a href=\"mailto:"+html(email)+"\" style=\"color:#3c5266;text-decoration:underline;\">"+html(email)+"</a>";
    }
    private static String dinero(String moneda,BigDecimal importe) {
        return ("DOLARES".equals(moneda)?"US$ ":"S/ ")+String.format(Locale.US,"%,.2f",importe);
    }
    private static String html(String texto){return HtmlUtils.htmlEscape(Objects.toString(texto,""),"UTF-8");}
}
