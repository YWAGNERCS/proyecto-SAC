package com.bomerp.cobranza.recordatorio;

import com.bomerp.cobranza.cobro.dto.CuentaPorCobrarDTO;
import com.bomerp.cobranza.cobro.service.CobranzaService;
import com.bomerp.config.RecursoNoEncontradoException;
import com.bomerp.config.ReglaNegocioException;
import com.bomerp.notificaciones.notificacion.service.NotificadorCorreo;
import com.bomerp.ventas.venta.service.VentaService;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.net.URLEncoder;
import static com.bomerp.cobranza.recordatorio.RecordatorioCobranza.*;

@Service
public class RecordatorioCobranzaService {
    private final VentaService ventas;
    private final CobranzaService cobranza;
    private final RecordatorioCobranzaRepository repo;
    private final NotificadorCorreo correo;
    private final TransactionTemplate tx;
    private final PlantillaCorreoRecordatorio plantilla;
    public RecordatorioCobranzaService(VentaService ventas,CobranzaService cobranza,
            RecordatorioCobranzaRepository repo,NotificadorCorreo correo,PlatformTransactionManager tm,PlantillaCorreoRecordatorio plantilla) {
        this.ventas=ventas; this.cobranza=cobranza;this.repo=repo;this.correo=correo;this.tx=new TransactionTemplate(tm);this.plantilla=plantilla;
    }
    public record Borrador(Long ventaId,String cliente,String moneda,BigDecimal pagoPendienteJD,
            BigDecimal constanciaPendiente,String telefono,String correo,String asunto,String mensaje,String revision,
            String documento,LocalDate vencimiento) {}
    public record Solicitud(@NotNull java.util.UUID id,@NotNull Canal canal,
            @NotBlank @Size(max=254) String destinatario,@NotBlank @Size(max=180) String asunto,
            @NotBlank @Size(max=4000) String mensaje,@NotBlank @Pattern(regexp="[a-f0-9]{64}") String revision,
            @AssertTrue boolean confirmado) {}
    public record Resultado(String id,String estado,String canal,String destinatario,String asunto,
            LocalDateTime fecha,String mensaje,String enlace,Long ventaId,String solicitadoPor,
            String confirmadoPor,LocalDateTime confirmadoEn) {}
    public record ConfirmacionWhatsapp(@AssertTrue boolean confirmado) {}

    @Transactional(readOnly=true)
    public Borrador revisar(Long ventaId) {
        var venta=ventas.obtenerPorIdPublico(ventaId);
        var c=cobranza.porCobrar(venta.getCliente().getId()).stream().filter(f->f.ventaId().equals(ventaId))
                .findFirst().orElseThrow(()->new ReglaNegocioException("Esta venta ya no tiene pagos ni constancias pendientes. Actualice Cobranza."));
        String documento=c.comprobante()!=null?"del comprobante "+c.comprobante():"de la venta #"+ventaId;
        String constancia="RETENCION".equals(c.tipoDeduccion())?"comprobante de retención":"constancia de detracción";
        String mensaje="Hola, "+c.clienteNombre()+". Le saludamos de JD Refrigeración. ";
        if(c.netoPorCobrar().signum()==0) mensaje+="El pago directo a JD "+documento+" está cubierto. Solo falta acreditar la "+constancia+" por "+monto(c,c.deduccionPendiente())+". Por favor, envíenos la constancia si ya realizó el depósito o la retención. Gracias.";
        else {
            mensaje+="El pago directo a JD pendiente "+documento+" es "+monto(c,c.netoPorCobrar())+".";
            if(c.fechaLimitePago()!=null) mensaje+=" "+(c.diasAtraso()>0?"Venció el ":"Vence el ")+c.fechaLimitePago()+".";
            if(c.deduccionPendiente().signum()>0) mensaje+=" Además, falta acreditar la "+constancia+" por "+monto(c,c.deduccionPendiente())+".";
            mensaje+=" Si ya realizó el pago, por favor envíenos el comprobante. Gracias.";
        }
        String revision=hash(List.of(ventaId.toString(),c.clienteNombre(),c.moneda(),c.saldo().stripTrailingZeros().toPlainString(),
                c.netoPorCobrar().stripTrailingZeros().toPlainString(),c.deduccionPendiente().stripTrailingZeros().toPlainString(),
                Objects.toString(c.comprobante(),""),Objects.toString(c.fechaLimitePago(),""),LocalDate.now().toString()).toString());
        return new Borrador(ventaId,c.clienteNombre(),c.moneda(),c.netoPorCobrar(),c.deduccionPendiente(),
                Objects.toString(venta.getCliente().getTelefono(),""),Objects.toString(venta.getCliente().getCorreo(),""),
                "JD Refrigeración · Recordatorio "+(c.comprobante()!=null?c.comprobante():"venta #"+ventaId),mensaje,revision,c.comprobante(),c.fechaLimitePago());
    }

    /** Persiste el intento antes de contactar SMTP; un ID confirmado nunca vuelve a enviarse. */
    public Resultado confirmar(Long ventaId,Solicitud s,String usuario) {
        if(!s.confirmado()) throw new IllegalArgumentException("Revise y confirme el mensaje antes de enviarlo.");
        if(s.mensaje().getBytes(StandardCharsets.UTF_8).length>4000)throw new IllegalArgumentException("El mensaje es demasiado largo. Redúzcalo antes de confirmar.");
        String destinatario=normalizar(s.canal(),s.destinatario());
        if(s.asunto().contains("\r")||s.asunto().contains("\n")) throw new IllegalArgumentException("El asunto debe tener una sola línea.");
        boolean[] nuevo={false};
        Borrador[] datosRevisados={null};
        RecordatorioCobranza intento=tx.execute(t->{
            ventas.obtenerParaCobro(ventaId);
            var previo=repo.findById(s.id().toString());
            if(previo.isPresent()) {
                var p=previo.get();
                if(!p.getVentaId().equals(ventaId)||!p.getSolicitadoPor().equals(usuario)||p.getCanal()!=s.canal()
                        ||!p.getDestinatario().equals(destinatario)||!p.getAsunto().equals(s.asunto().strip())
                        ||!p.getMensaje().equals(s.mensaje().strip())||!p.getRevision().equals(s.revision()))
                    throw new ReglaNegocioException("Este intento ya fue confirmado con otros datos. Prepare un nuevo recordatorio.");
                return p;
            }
            datosRevisados[0]=revisar(ventaId);
            if(!datosRevisados[0].revision().equals(s.revision())) throw new ReglaNegocioException("El saldo cambió desde la revisión. Actualice el recordatorio antes de enviarlo.");
            var r=new RecordatorioCobranza();r.setId(s.id().toString());r.setVentaId(ventaId);r.setSolicitadoPor(usuario);
            r.setCanal(s.canal());r.setDestinatario(destinatario);r.setAsunto(s.asunto().strip());r.setMensaje(s.mensaje().strip());
            r.setRevision(s.revision());r.setCreadoEn(LocalDateTime.now());r.setActualizadoEn(r.getCreadoEn());
            r.setEstado(s.canal()==Canal.CORREO?Estado.ENVIANDO:Estado.PREPARADO_WHATSAPP);
            nuevo[0]=true;return repo.saveAndFlush(r);
        });
        if(nuevo[0]&&intento.getCanal()==Canal.CORREO) {
            Estado finalizado;
            try {
                correo.enviarConAdjuntos(new NotificadorCorreo.MensajeCorreo(intento.getDestinatario(),intento.getAsunto(),
                        plantilla.generar(datosRevisados[0],intento.getMensaje()),
                        List.of(),"<"+intento.getId()+"@recordatorios.sgejd.local>"));
                finalizado=Estado.ACEPTADO_SMTP;
            } catch(NotificadorCorreo.CorreoNoEnviadoException e) {
                finalizado=e.getCause()==null?Estado.FALLIDO:Estado.INCIERTO;
            } catch(RuntimeException e) {finalizado=Estado.INCIERTO;}
            Estado estado=finalizado;
            intento=tx.execute(t->{var r=repo.findById(s.id().toString()).orElseThrow();r.setEstado(estado);r.setActualizadoEn(LocalDateTime.now());return repo.saveAndFlush(r);});
        }
        return resultado(intento);
    }

    @Transactional(readOnly=true)
    public List<Resultado> historial(Long ventaId) {
        ventas.obtenerPorIdPublico(ventaId);
        return repo.findTop10ByVentaIdOrderByCreadoEnDesc(ventaId).stream().map(this::resultado).toList();
    }
    @Transactional(readOnly=true)
    public List<Resultado> ultimos(List<Long> ids) {
        if(ids==null||ids.isEmpty()||ids.size()>200||ids.stream().anyMatch(id->id==null||id<=0))
            throw new IllegalArgumentException("Consulte entre 1 y 200 ventas válidas.");
        return repo.ultimosPorCanal(ids).stream().map(this::resultado).toList();
    }
    @Transactional
    public Resultado confirmarWhatsapp(Long ventaId,String id,ConfirmacionWhatsapp solicitud,String usuario) {
        if(!solicitud.confirmado()) throw new IllegalArgumentException("Confirme que pulsó Enviar en WhatsApp.");
        ventas.obtenerParaCobro(ventaId);
        var r=repo.findById(id).filter(x->x.getVentaId().equals(ventaId))
                .orElseThrow(()->new RecursoNoEncontradoException("Recordatorio no encontrado."));
        if(r.getCanal()!=Canal.WHATSAPP) throw new ReglaNegocioException("Solo WhatsApp admite confirmación manual.");
        if(r.getEstado()==Estado.WHATSAPP_CONFIRMADO)return resultado(r);
        if(r.getEstado()!=Estado.PREPARADO_WHATSAPP)throw new ReglaNegocioException("Este recordatorio no está preparado para WhatsApp.");
        r.setEstado(Estado.WHATSAPP_CONFIRMADO);r.setConfirmadoPor(usuario);r.setConfirmadoEn(LocalDateTime.now());
        r.setActualizadoEn(r.getConfirmadoEn());return resultado(repo.saveAndFlush(r));
    }
    private Resultado resultado(RecordatorioCobranza r) {
        String mensaje=switch(r.getEstado()) {
            case PREPARADO_WHATSAPP -> "Mensaje preparado. Ábrelo en WhatsApp, revísalo y pulsa Enviar allí. SGE-JD no puede confirmar si lo enviaste.";
            case WHATSAPP_CONFIRMADO -> "Envío confirmado manualmente por "+r.getConfirmadoPor()+". SGE-JD no verifica la entrega ni la lectura en WhatsApp.";
            case ACEPTADO_SMTP -> "El servidor de correo aceptó el mensaje. Esto no confirma su entrega en la bandeja del cliente.";
            case FALLIDO -> "El correo no se envió. Revise la configuración de correo antes de preparar otro intento.";
            case ENVIANDO -> "El envío está en curso o pendiente de confirmar. Consulte el historial antes de intentar enviarlo de nuevo.";
            case INCIERTO -> "No se pudo confirmar el resultado del correo. No se repetirá este intento automáticamente; revise el correo antes de preparar otro.";
        };
        return new Resultado(r.getId(),r.getEstado().name(),r.getCanal().name(),r.getDestinatario(),r.getAsunto(),r.getCreadoEn(),mensaje,
                r.getCanal()==Canal.WHATSAPP&&r.getEstado()==Estado.PREPARADO_WHATSAPP?"https://wa.me/"+r.getDestinatario()+"?text="+URLEncoder.encode(r.getMensaje(),StandardCharsets.UTF_8):null,
                r.getVentaId(),r.getSolicitadoPor(),r.getConfirmadoPor(),r.getConfirmadoEn());
    }
    private String normalizar(Canal canal,String valor) {
        if(canal==Canal.WHATSAPP) {
            if(!valor.matches("[+0-9() .-]+")) throw new IllegalArgumentException("Indique un teléfono válido para WhatsApp.");
            String n=valor.replaceAll("\\D","");if(n.length()==9)n="51"+n;
            if(!n.matches("[1-9][0-9]{8,14}"))throw new IllegalArgumentException("Indique un teléfono con código de país; para Perú se admite el celular de 9 dígitos.");
            return n;
        }
        String email=valor.strip();
        if(!email.matches("[^\\s@<>,;]+@[^\\s@<>,;]+\\.[^\\s@<>,;]+")||email.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(test|invalid|example)$"))
            throw new IllegalArgumentException("Indique un correo real y válido para este recordatorio.");
        return email;
    }
    private String monto(CuentaPorCobrarDTO c,BigDecimal n) {return (c.moneda().equals("DOLARES")?"US$ ":"S/ ")+n.setScale(2).toPlainString();}
    private String hash(String valor) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(valor.getBytes(StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
}
