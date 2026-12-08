package com.bomerp.reportes.mensual;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity @Table(name="REVISION_DOCUMENTO_MENSUAL") @Getter @Setter @NoArgsConstructor
public class RevisionDocumentoMensual {
    @Id @Column(length=80) private String clave;
    @Column(nullable=false,length=7) private String periodo;
    @Column(nullable=false,length=20) private String estadoCredito="PENDIENTE";
    @Column(precision=14,scale=2) private BigDecimal creditoValidado;
    @Column(nullable=false,length=500) private String sustento;
    @Column(nullable=false,length=100) private String usuario;
    @Column(nullable=false) private LocalDateTime actualizado;
    @Version private Long version;
}
