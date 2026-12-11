package com.bomerp.facturacion.facturacion.service;

import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.ventas.venta.event.VentaAnuladaEvent;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Facturación reacciona a lo que pasa en Ventas (ADR-002: Ventas publica, Facturación escucha).
 * Corre dentro de la transacción de la venta.
 */
@Component
@Slf4j
public class VentasFacturacionListener {

    private final FacturacionService facturacionService;

    public VentasFacturacionListener(FacturacionService facturacionService) {
        this.facturacionService = facturacionService;
    }

    /**
     * Comprobante aceptado por SUNAT: recién ahora se pide su envío por correo al cliente (PDF + XML firmado). Solo deja
     * la solicitud en Oracle y la pone en la cola de correos: no frena la cola de envíos a SUNAT. Si el evento llega
     * dos veces, la segunda no crea otra solicitud.
     */
    @EventListener
    public void alAceptarComprobante(EnvioSunatService.ComprobanteAceptadoEvent evento) {
        try {
            facturacionService.enviarFacturaCorreoSiTieneCorreo(evento.comprobanteId());
        } catch (Exception e) {
            log.warn("Comprobante {} aceptado, pero no se pudo enviar por correo: {}", evento.comprobanteId(), e.getMessage());
        }
    }

    /**
     * Protección del envío (EnvioSunatService): un comprobante de una venta anulada iba a salir sin su nota
     * de crédito. Se crea aquí, dentro de la transacción del envío; si falla, el comprobante no se envía.
     */
    @EventListener
    public void alEnviarComprobanteDeVentaAnulada(EnvioSunatService.VentaAnuladaSinNotaEvent evento) {
        facturacionService.emitirNotaCreditoPorAnulacion(evento.ventaId(), "Anulación de la operación (venta #" + evento.ventaId() + ")")
                .ifPresent(nc -> log.info("Venta {} anulada: nota de crédito {}-{} creada al enviar su comprobante",
                        evento.ventaId(), nc.getSerie(), nc.getNumero()));
    }

    /** Venta anulada: nota de crédito que anula su comprobante aceptado. */
    @EventListener
    @Order(2)
    public void alAnularVenta(VentaAnuladaEvent evento) {
        String nota = facturacionService
                .emitirNotaCreditoPorAnulacion(evento.ventaId(), "Anulación de la operación (venta #" + evento.ventaId() + ")")
                .map(nc -> nc.getSerie() + "-" + nc.getNumero())
                .orElse("no requerida");
        log.info("Venta {} anulada: nota de crédito {}", evento.ventaId(), nota);
    }
}
