package com.bomerp.reportes.mensual;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity @Table(name="SALDO_ANTERIOR_MENSUAL") @Getter @Setter @NoArgsConstructor
public class SaldoAnteriorMensual {
    @Id @Column(length=7) private String periodo;
    @Column(nullable=false,precision=14,scale=2) private BigDecimal igv=BigDecimal.ZERO;
    @Column(nullable=false,precision=14,scale=2) private BigDecimal renta=BigDecimal.ZERO;
    @Column(nullable=false,length=500) private String sustento;
    @Column(nullable=false,length=100) private String usuario;
    @Column(nullable=false) private LocalDateTime actualizado;
    @Version private Long version;
}
