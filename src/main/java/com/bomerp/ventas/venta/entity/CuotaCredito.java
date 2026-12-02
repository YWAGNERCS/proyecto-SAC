package com.bomerp.ventas.venta.entity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
@Embeddable
@lombok.Setter @lombok.Getter @lombok.NoArgsConstructor @lombok.AllArgsConstructor
public class CuotaCredito {
 @Column(nullable=false) private LocalDate vencimiento;
 @Column(nullable=false, precision=12, scale=2) private BigDecimal monto;
}
