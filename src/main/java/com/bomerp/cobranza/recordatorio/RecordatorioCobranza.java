package com.bomerp.cobranza.recordatorio;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity @Table(name="recordatorios_cobranza",indexes=@Index(name="IX_RECORDATORIO_COBRO_VENTA",columnList="venta_id,creado_en")) @Getter @Setter
public class RecordatorioCobranza {
    public enum Canal { WHATSAPP, CORREO }
    public enum Estado { PREPARADO_WHATSAPP, WHATSAPP_CONFIRMADO, ENVIANDO, ACEPTADO_SMTP, FALLIDO, INCIERTO }
    @Id @Column(length=36) private String id;
    @Column(name="venta_id",nullable=false) private Long ventaId;
    @Column(name="solicitado_por",nullable=false,length=100) private String solicitadoPor;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) private Canal canal;
    @Column(nullable=false,length=254) private String destinatario;
    @Column(nullable=false,length=180) private String asunto;
    @Column(nullable=false,length=4000) private String mensaje;
    @Column(nullable=false,length=64) private String revision;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=24) private Estado estado;
    @Column(name="creado_en",nullable=false) private LocalDateTime creadoEn;
    @Column(name="actualizado_en",nullable=false) private LocalDateTime actualizadoEn;
    @Column(name="confirmado_por",length=100) private String confirmadoPor;
    @Column(name="confirmado_en") private LocalDateTime confirmadoEn;
}
