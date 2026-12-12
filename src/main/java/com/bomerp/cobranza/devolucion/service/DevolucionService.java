package com.bomerp.cobranza.devolucion.service;

import com.bomerp.cobranza.cobro.service.CobranzaService;
import com.bomerp.cobranza.devolucion.dto.DevolucionRequestDTO;
import com.bomerp.cobranza.devolucion.dto.DevolucionResponseDTO;
import com.bomerp.cobranza.devolucion.entity.Devolucion;
import com.bomerp.cobranza.devolucion.repository.DevolucionRepository;
import com.bomerp.config.RecursoNoEncontradoException;
import com.bomerp.config.ReglaNegocioException;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.venta.event.VentaAnuladaEvent;
import com.bomerp.clientes.general.integration.Cliente;
import jakarta.persistence.EntityManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Devoluciones por ventas anuladas (auditorÃ­a A8): lo que el cliente pagÃ³ de una venta
 * que luego se anulÃ³ queda PENDIENTE de devolver hasta que se registra cÃ³mo se devolviÃ³.
 */
@Service
@Transactional
@Slf4j
public class DevolucionService {

    private final DevolucionRepository devolucionRepository;
    private final CobranzaService cobranzaService;
    /** Referencias a la venta y al cliente por su id, sin consultarlos (ADR-008). */
    private final EntityManager em;

    public DevolucionService(DevolucionRepository devolucionRepository, CobranzaService cobranzaService,
                             EntityManager em) {
        this.devolucionRepository = devolucionRepository;
        this.cobranzaService = cobranzaService;
        this.em = em;
    }

    /**
     * Corre dentro de la transacciÃ³n de la anulaciÃ³n: si no se puede guardar la devoluciÃ³n,
     * la venta tampoco queda anulada.
     */
    @EventListener
    public void alAnularVenta(VentaAnuladaEvent evento) {
        // ADR-008: todo sale del evento. Ya no se le pregunta a Ventas por la venta anulada; lo pagado es dato de
        // Cobranza (sus abonos) o, si se pagÃ³ al contado, el total que trae el evento.
        BigDecimal pagado = cobranzaService.pagadoDe(evento.ventaId(), evento.total(), evento.pagada(),evento.contadoDeclarado());
        if (pagado.signum() <= 0 || devolucionRepository.existsByVentaId(evento.ventaId())) {
            return;
        }
        Devolucion devolucion = new Devolucion();
        devolucion.setVenta(em.getReference(Venta.class, evento.ventaId()));
        devolucion.setCliente(em.getReference(Cliente.class, evento.clienteId()));
        devolucion.setMoneda(evento.moneda());
        devolucion.setMonto(pagado);
        devolucion.setFechaAnulacion(evento.fechaAnulacion() != null ? evento.fechaAnulacion() : LocalDate.now());
        devolucionRepository.save(devolucion);
        log.info("Venta {} ({}) anulada con {} {} ya pagados: devoluciÃ³n pendiente", evento.ventaId(),
                evento.documento() != null ? evento.documento() : "sin comprobante", pagado, evento.moneda());
    }

    @EventListener
    public void alDevolverParcial(com.bomerp.ventas.venta.event.DevolucionParcialEvent evento) {
        BigDecimal pagado = cobranzaService.pagadoDe(evento.ventaId(), evento.totalOriginal(), evento.contado(),evento.contadoDeclarado());
        BigDecimal exceso = pagado.subtract(evento.totalExigible()).max(BigDecimal.ZERO);
        BigDecimal nuevo = exceso.subtract(devolucionRepository.totalReservado(evento.ventaId()));
        if (nuevo.signum() > 0) {
            Devolucion d = new Devolucion();
            d.setVenta(em.getReference(Venta.class, evento.ventaId()));
            d.setCliente(em.getReference(Cliente.class, evento.clienteId()));
            d.setMoneda(evento.moneda()); d.setMonto(nuevo); d.setFechaAnulacion(LocalDate.now());
            d.setNotas("Devolución parcial mediante nota de crédito. Registrar el reembolso efectivo por separado.");
            devolucionRepository.save(d);
        }
    }

    @Transactional(readOnly = true)
    public List<DevolucionResponseDTO> listar(Devolucion.Estado estado, Long clienteId) {
        return devolucionRepository.buscar(estado, clienteId).stream().map(DevolucionResponseDTO::desdeEntidad).toList();
    }

    /** PENDIENTE -> DEVUELTA. Fecha: hoy por defecto; ni futura ni anterior a la anulaciÃ³n. */
    public DevolucionResponseDTO registrar(Long id, DevolucionRequestDTO dto) {
        // Bloqueada (revisiÃ³n externa): dos registros simultÃ¡neos no pisan la fecha, el mÃ©todo ni el NÂ° de operaciÃ³n
        Devolucion devolucion = devolucionRepository.bloquear(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("DevoluciÃ³n no encontrada: " + id));
        if (devolucion.getEstado() == Devolucion.Estado.DEVUELTA) {
            throw new ReglaNegocioException("La devoluciÃ³n #" + id + " ya se registrÃ³ el "
                    + devolucion.getFechaDevolucion() + ".");
        }
        LocalDate fecha = dto.fecha() != null ? dto.fecha() : LocalDate.now();
        if (fecha.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha de la devoluciÃ³n no puede ser futura.");
        }
        if (fecha.isBefore(devolucion.getFechaAnulacion())) {
            throw new IllegalArgumentException("La fecha de la devoluciÃ³n no puede ser anterior a la anulaciÃ³n ("
                    + devolucion.getFechaAnulacion() + ").");
        }
        devolucion.setEstado(Devolucion.Estado.DEVUELTA);
        devolucion.setFechaDevolucion(fecha);
        devolucion.setMetodoPago(dto.metodoPago());
        devolucion.setReferencia(vacioANulo(dto.referencia()));
        devolucion.setNotas(vacioANulo(dto.notas()));
        log.info("DevoluciÃ³n {} registrada: {} {} a {}", id, devolucion.getMonto(), devolucion.getMoneda(),
                devolucion.getCliente().getNombreORazonSocial());
        return DevolucionResponseDTO.desdeEntidad(devolucion);
    }

    private static String vacioANulo(String texto) {
        return texto == null || texto.isBlank() ? null : texto.trim();
    }
}
