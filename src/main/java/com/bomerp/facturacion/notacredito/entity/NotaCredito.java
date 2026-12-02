package com.bomerp.facturacion.notacredito.entity;

import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.facturacion.comprobante.entity.EnvioSunat;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Nota de crédito electrónica: anula (total) un comprobante ya aceptado por SUNAT.
 * Un comprobante emitido no se borra ni se edita; se corrige emitiendo esta nota
 * que lo referencia. Serie FC01 para facturas y BC01 para boletas.
 */
@Entity
@Table(name = "NOTAS_CREDITO", uniqueConstraints = @UniqueConstraint(name = "UK_NOTA_CREDITO_SERIE_NUMERO", columnNames = {"serie", "numero"}))
@Getter
@Setter
@NoArgsConstructor
public class NotaCredito {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 4)
    private String serie;

    @Column(nullable = false, length = 8)
    private String numero;

    @Column(nullable = false)
    private LocalDate fechaEmision = LocalDate.now();

    @Column(nullable = false, length = 250)
    private String motivo;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal total;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private Comprobante.EstadoSunat estadoSunat = Comprobante.EstadoSunat.PENDIENTE;

    /** Ambiente fijado al aceptar la nota; nunca se deduce de la configuración actual. */
    @Enumerated(EnumType.STRING)
    @Column(name = "ambiente_emision", length = 13, updatable = true)
    private Comprobante.AmbienteEmision ambienteEmision;

    @Column(length = 500)
    private String enlacePdf;

    @Column(length = 500)
    private String enlaceXml;

    /** Comprobante que esta nota anula (una sola nota por comprobante: anulación total). */
    @ManyToOne
    @JoinColumn(name = "comprobante_id", nullable = false)
    private Comprobante comprobanteReferencia;

    @Column(name = "codigo_motivo", nullable = false, length = 2)
    private String codigoMotivo = "01";

    /** Evita duplicar una devolución si el navegador repite la solicitud. */
    @Column(name = "solicitud_id", unique = true, length = 36)
    private String solicitudId;

    @Column(name = "registrado_por", length = 100)
    private String registradoPor;

    @ElementCollection
    @CollectionTable(name = "LINEAS_NOTA_CREDITO", joinColumns = @JoinColumn(name = "nota_id"))
    @OrderColumn(name = "orden")
    private java.util.List<LineaNotaCredito> lineas = new java.util.ArrayList<>();

    public boolean parcial() { return "07".equals(codigoMotivo); }

    public BigDecimal calcularBase() {
        return parcial() ? lineas.stream().map(LineaNotaCredito::getBase).reduce(BigDecimal.ZERO, BigDecimal::add)
                : comprobanteReferencia.getVenta().calcularSubtotal();
    }

    public BigDecimal calcularIgv() { return total.subtract(calcularBase()); }

    /** Respuesta de SUNAT al último envío (código, mensaje, XML firmado y CDR). */
    @Embedded
    private EnvioSunat envio = new EnvioSunat();

    public EnvioSunat getEnvio() {
        if (envio == null) envio = new EnvioSunat();
        return envio;
    }

    /** Serie-número del comprobante anulado (para el PDF, el envío a la OSE y la API). */
    public String getNumeroComprobanteReferencia() {
        return comprobanteReferencia != null
                ? comprobanteReferencia.getSerie() + "-" + comprobanteReferencia.getNumero()
                : null;
    }

}
