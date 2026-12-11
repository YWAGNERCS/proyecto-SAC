package com.bomerp.servicios.orden.service;

import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.catalogo.producto.service.ProductoService;
import com.bomerp.clientes.cliente.service.ClienteService;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.clientes.sede.entity.SedeCliente;
import com.bomerp.clientes.sede.service.SedeClienteService;
import com.bomerp.config.RecursoNoEncontradoException;
import com.bomerp.config.ReglaNegocioException;
import com.bomerp.config.StockInsuficienteException;
import com.bomerp.postventa.equipo.dto.EquipoDTO;
import com.bomerp.postventa.equipo.entity.EquipoInstalado;
import com.bomerp.postventa.equipo.service.EquipoInstaladoService;
import com.bomerp.postventa.mantenimiento.entity.Mantenimiento;
import com.bomerp.postventa.mantenimiento.service.MantenimientoService;
import com.bomerp.postventa.mantenimiento.service.VisitaActualizada;
import com.bomerp.servicios.orden.dto.OrdenDTO;
import com.bomerp.servicios.orden.entity.MaterialOrden;
import com.bomerp.servicios.orden.entity.OrdenTrabajo;
import com.bomerp.servicios.orden.repository.OrdenTrabajoRepository;
import com.bomerp.ventas.venta.dto.VentaResponseDTO;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.venta.service.VentaService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Órdenes de trabajo: PROGRAMADA → REALIZADA (al cerrarla) o CANCELADA.
 *
 * Reglas:
 *  - La sede, la venta, la visita de mantenimiento y el equipo (si se indican) son del mismo cliente.
 *  - Una orden con visita de mantenimiento es de tipo MANTENIMIENTO, y esa visita está PENDIENTE y
 *    no tiene otra orden programada.
 *  - Solo se edita, cierra o cancela una orden PROGRAMADA.
 *  - Al cerrar: fecha no futura; los materiales son productos con stock (MATERIAL_SERVICIO), hay stock
 *    suficiente y se descuenta; los equipos instalados solo en órdenes de INSTALACION; la visita de
 *    mantenimiento queda REALIZADA.
 *  - Solo una orden REALIZADA puede tener una venta vigente, y solo con servicios (mano de obra): los materiales
 *    ya descontaron stock al cerrar la orden.
 */
@Service
@Transactional
@Slf4j
public class OrdenTrabajoService {

    private final OrdenTrabajoRepository ordenRepository;
    private final ClienteService clienteService;
    private final SedeClienteService sedeService;
    private final ProductoService productoService;
    private final VentaService ventaService;
    private final MantenimientoService mantenimientoService;
    private final EquipoInstaladoService equipoService;
    private final JdbcTemplate jdbc;
    private final com.bomerp.servicios.recordatorio.RecordatorioService recordatorios;

    public OrdenTrabajoService(OrdenTrabajoRepository ordenRepository, ClienteService clienteService,
                               SedeClienteService sedeService, ProductoService productoService, VentaService ventaService,
                               MantenimientoService mantenimientoService, EquipoInstaladoService equipoService,
                               JdbcTemplate jdbc, com.bomerp.servicios.recordatorio.RecordatorioService recordatorios) {
        this.ordenRepository = ordenRepository;
        this.clienteService = clienteService;
        this.sedeService = sedeService;
        this.productoService = productoService;
        this.ventaService = ventaService;
        this.mantenimientoService = mantenimientoService;
        this.equipoService = equipoService;
        this.jdbc = jdbc;
        this.recordatorios = recordatorios;
    }

    @Transactional(readOnly = true)
    public List<OrdenDTO.Response> listar(OrdenTrabajo.Estado estado, Long clienteId, String tecnico,
                                          LocalDate desde, LocalDate hasta) {
        if (desde != null && hasta != null && desde.isAfter(hasta)) {
            throw new IllegalArgumentException("La fecha 'desde' no puede ser posterior a 'hasta'.");
        }
        String filtroTecnico = tecnico == null || tecnico.isBlank() ? null : tecnico.trim();
        return ordenRepository.buscar(estado, clienteId, filtroTecnico, desde, hasta).stream().map(this::aDto).toList();
    }

    @Transactional(readOnly = true)
    public OrdenDTO.Response obtener(Long id) {
        OrdenTrabajo orden = buscar(id);
        return aDtoConFacturacion(orden, tarifaContrato(orden));
    }

    @Transactional(readOnly = true)
    public List<String> tecnicos() {
        return ordenRepository.tecnicos();
    }

    /** @param usuario preferred_username del token de quien la programa */
    public OrdenDTO.Response crear(OrdenDTO.Request dto, String usuario) {
        OrdenTrabajo o = new OrdenTrabajo();
        o.setRegistradoPor(usuario);
        aplicar(o, dto);
        aplicarCobertura(o, dto.condicionCobro(), dto.motivoCobertura(), usuario);
        OrdenTrabajo guardada = ordenRepository.save(o);
        if (guardada.getMantenimientoId() != null) {
            mantenimientoService.programarPorOrden(guardada.getMantenimientoId(), guardada.getFechaProgramada(), guardada.getTecnico(), guardada.getId());
        }
        log.info("Orden de trabajo {} programada: {} para {} el {} ({})", guardada.getId(), guardada.getTipo(),
                guardada.getCliente().getNombreORazonSocial(), guardada.getFechaProgramada(), guardada.getTecnico());
        return aDto(guardada);
    }

    public OrdenDTO.Response actualizar(Long id, OrdenDTO.Request dto) {
        return actualizar(id, dto, null);
    }
    public OrdenDTO.Response actualizar(Long id, OrdenDTO.Request dto, String usuario) {
        OrdenTrabajo o = bloquearParaCambiar(id, "editar", dto.mantenimientoId());
        Long visitaAnterior = o.getMantenimientoId();
        aplicar(o, dto);
        aplicarCobertura(o, dto.condicionCobro(), dto.motivoCobertura(), usuario);
        if (visitaAnterior != null && !visitaAnterior.equals(o.getMantenimientoId())) {
            mantenimientoService.asignarTecnico(visitaAnterior, null);
        }
        OrdenTrabajo guardada = ordenRepository.save(o);
        if (guardada.getMantenimientoId() != null) {
            mantenimientoService.programarPorOrden(guardada.getMantenimientoId(), guardada.getFechaProgramada(), guardada.getTecnico(), guardada.getId());
        }
        return aDto(guardada);
    }

    /** Cierra la orden: lo hecho, quién lo recibió, materiales usados (descuentan stock) y equipos instalados. */
    public OrdenDTO.Response cerrar(Long id, OrdenDTO.Cierre dto, String usuario) {
        OrdenTrabajo o = bloquearParaCambiar(id, "cerrar", null);
        LocalDate fecha = dto.fechaRealizada() != null ? dto.fechaRealizada() : LocalDate.now();
        if (fecha.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha en que se hizo el trabajo no puede ser futura.");
        }
        List<OrdenDTO.MaterialRequest> materiales = dto.materiales() != null ? dto.materiales() : List.of();
        List<OrdenDTO.EquipoInstaladoRequest> equipos = dto.equipos() != null ? dto.equipos() : List.of();
        if (!equipos.isEmpty() && o.getTipo() != OrdenTrabajo.Tipo.INSTALACION) {
            throw new IllegalArgumentException("Solo una orden de INSTALACIÓN registra equipos instalados.");
        }

        // ── Materiales: primero se valida todo y después se descuenta (nada a medias) ──
        Set<Long> vistos = new HashSet<>();
        List<Producto> productos = new java.util.ArrayList<>();
        for (OrdenDTO.MaterialRequest m : materiales) {
            if (!vistos.add(m.productoId())) {
                throw new IllegalArgumentException("El material #" + m.productoId() + " está repetido: sume las cantidades.");
            }
            Producto p = productoService.obtenerPorId(m.productoId());
            if (!p.controlaStock()) {
                throw new IllegalArgumentException("'" + p.getNombre() + "' no es un material con stock (es "
                        + p.descripcionTipoArea() + "): los equipos se registran como equipos instalados y la mano de obra se factura.");
            }
            productos.add(p);
        }
        java.util.Map<Long, Integer> usados = new java.util.HashMap<>();
        materiales.forEach(m -> usados.put(m.productoId(), m.cantidad()));
        productoService.descontarStock(usados);   // valida y descuenta con los productos bloqueados
        for (int i = 0; i < materiales.size(); i++) {
            Producto p = productos.get(i);
            o.agregarMaterial(new MaterialOrden(p, materiales.get(i).cantidad()));
        }

        o.setEstado(OrdenTrabajo.Estado.REALIZADA);
        o.setFechaRealizada(fecha);
        o.setTrabajoRealizado(dto.trabajoRealizado().trim());
        o.setRecibidoPor(dto.recibidoPor().trim());
        o.setObservaciones(vacioANulo(dto.observaciones()));
        o.setCerradoPor(usuario);
        OrdenTrabajo guardada = ordenRepository.save(o);

        for (OrdenDTO.EquipoInstaladoRequest e : equipos) {
            equipoService.registrarEquipo(new EquipoDTO.Registro(
                    guardada.getCliente().getId(),
                    guardada.getSede() != null ? guardada.getSede().getId() : null,
                    e.productoId(), e.numeroSerie(), e.ubicacion(), fecha, e.mesesGarantia(), e.frecuenciaMeses(),
                    guardada.getVenta() != null ? guardada.getVenta().getId() : null,
                    null), guardada.getId());
        }
        if (guardada.getMantenimientoId() != null) {
            mantenimientoService.realizarPorOrden(guardada.getMantenimientoId(), fecha, guardada.getTecnico(), guardada.getId());
        }
        if (dto.recordatorio() != null) recordatorios.configurar(guardada.getId(), dto.recordatorio());
        log.info("Orden de trabajo {} realizada por {}: {} material(es), {} equipo(s) instalado(s)",
                id, guardada.getTecnico(), materiales.size(), equipos.size());
        return aDto(guardada, tarifaContrato(guardada));
    }

    public OrdenDTO.Response cancelar(Long id, String motivo) {
        OrdenTrabajo o = bloquearParaCambiar(id, "cancelar", null);
        o.setEstado(OrdenTrabajo.Estado.CANCELADA);
        o.setMotivoCancelacion(motivo.trim());
        if (o.getMantenimientoId() != null) mantenimientoService.asignarTecnico(o.getMantenimientoId(), null);
        return aDto(ordenRepository.save(o));
    }

    /** Listener síncrono: si hay un cruce de horario, se revierte también la reprogramación de la visita. */
    @org.springframework.context.event.EventListener
    public void sincronizarVisita(VisitaActualizada evento) {
        for (OrdenTrabajo orden : ordenRepository.findByMantenimientoIdAndEstado(evento.id(), OrdenTrabajo.Estado.PROGRAMADA)) {
            OrdenTrabajo o = programada(orden.getId(), "actualizar desde la visita");
            switch (evento.estado()) {
                case REALIZADO -> throw new ReglaNegocioException("Cierre la orden de trabajo #" + o.getId() + " para completar esta visita.");
                case CANCELADO -> {
                    o.setEstado(OrdenTrabajo.Estado.CANCELADA);
                    String motivo = evento.motivo();
                    o.setMotivoCancelacion(motivo.length() > 300 ? motivo.substring(0, 300) : motivo);
                }
                case PENDIENTE -> {
                    o.setFechaProgramada(evento.fecha());
                    validarHorario(o);
                }
                default -> { }
            }
            ordenRepository.save(o);
        }
    }

    /**
     * Factura el servicio de una orden REALIZADA con una venta directa de mano de obra.
     * La venta calcula su detracción (es un servicio) y queda vinculada a la orden.
     */
    public OrdenDTO.Response facturar(Long id, OrdenDTO.Facturacion dto, String vendedorId, String vendedorNombre) {
        // Bloqueada hasta el fin de la transacción (revisión externa): dos "Facturar" simultáneos crearían
        // dos ventas; el segundo espera y encuentra ventaFacturadaId ya puesto.
        OrdenTrabajo o = ordenRepository.bloquear(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Orden de trabajo no encontrada: " + id));
        if (o.getEstado() != OrdenTrabajo.Estado.REALIZADA) {
            throw new ReglaNegocioException("Solo se factura una orden REALIZADA. La #" + id + " está " + o.getEstado() + ".");
        }
        if (!o.esFacturable()) {
            throw new ReglaNegocioException("La orden #" + id + " está registrada como " + o.getCondicionCobro()
                    + ": no corresponde generar una venta ni una deuda nueva.");
        }
        Long ventaAnterior = o.getVentaFacturadaId();
        if (ventaAnterior != null) {
            if (ventaService.obtenerPorIdPublico(ventaAnterior).getEstado() != Venta.EstadoVenta.ANULADA) {
                throw new ReglaNegocioException("La orden #" + id + " ya se facturó en la venta #" + ventaAnterior + ".");
            }
            ventaService.vincularOrdenDeOrigen(ventaAnterior, id);
        }
        OrdenDTO.TarifaContrato tarifa = tarifaContrato(o);
        validarTrabajoFacturado(dto);
        VentaResponseDTO venta = tarifa == null
                ? facturarPorCatalogo(o, dto, vendedorId, vendedorNombre)
                : facturarVisitaDeContrato(o, dto, tarifa, vendedorId, vendedorNombre);
        ventaService.vincularOrdenDeOrigen(venta.id(), id);
        o.setVentaFacturadaId(venta.id());
        log.info("Orden de trabajo {} facturada con la venta {}", id, venta.id());
        return aDtoConFacturacion(ordenRepository.save(o), tarifa);
    }

    /** Mismos precios y clasificación que la emisión, sin ventas, stock, eventos ni vínculo de facturación. */
    @Transactional(readOnly=true)
    public VentaService.ResumenVentaPrevia resumenFacturacion(Long id, OrdenDTO.Facturacion dto) {
        OrdenTrabajo o=ordenRepository.findById(id).orElseThrow(()->new RecursoNoEncontradoException("Orden de trabajo no encontrada: "+id));
        if(o.getEstado()!=OrdenTrabajo.Estado.REALIZADA || !o.esFacturable())
            throw new ReglaNegocioException("Solo se revisan órdenes realizadas con cobro pendiente.");
        if(o.getVentaFacturadaId()!=null && ventaService.obtenerPorIdPublico(o.getVentaFacturadaId()).getEstado()!=Venta.EstadoVenta.ANULADA)
            throw new ReglaNegocioException("La orden ya tiene una venta facturada.");
        validarTrabajoFacturado(dto);
        var tarifa=tarifaContrato(o);
        if(tarifa!=null) {
            validarItemDeVisita(dto);
            return ventaService.resumenVisitaDeContrato(o.getCliente().getId(),dto.items().getFirst().productoId(),
                    tarifa.montoSinIgv(),tarifa.moneda(),dto.tipoPago(),dto.diasCredito(),dto.tipoCambio(),dto.clasificacionDetraccion(),dto.trabajoContratado());
        }
        return ventaService.resumenDirecta(o.getCliente().getId(),itemsVenta(dto),dto.moneda(),dto.tipoCambio(),null,
                dto.clasificacionDetraccion(),dto.trabajoContratado());
    }

    private void validarTrabajoFacturado(OrdenDTO.Facturacion dto) {
        com.bomerp.ventas.tributos.TrabajoContratado.validar(dto.trabajoContratado(),dto.clasificacionDetraccion());
        if(dto.items()==null || dto.items().isEmpty()) throw new IllegalArgumentException("Seleccione al menos un servicio.");
        for(var item:dto.items()) if(!productoService.obtenerPorId(item.productoId()).esServicio())
            throw new IllegalArgumentException("La orden se factura con servicios de mano de obra; los materiales ya se descontaron al cerrarla.");
    }

    private List<VentaService.ItemVentaDTO> itemsVenta(OrdenDTO.Facturacion dto) {
        return dto.items().stream().map(i->new VentaService.ItemVentaDTO(i.productoId(),i.cantidad(),i.descuentoPorcentaje())).toList();
    }

    /** Clasificación comercial sin modificar el cierre técnico, materiales ni pagos. */
    public OrdenDTO.Response cobertura(Long id, OrdenDTO.Cobertura dto, String usuario) {
        OrdenTrabajo o = ordenRepository.bloquear(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Orden de trabajo no encontrada: " + id));
        if (o.getEstado() == OrdenTrabajo.Estado.CANCELADA)
            throw new ReglaNegocioException("No se cambia la cobertura de una orden cancelada.");
        if (o.getVentaFacturadaId() != null)
            throw new ReglaNegocioException("Esta orden ya tiene una venta emitida: su condición de cobro no se puede cambiar. Revise la venta o registre una nueva atención.");
        aplicarCobertura(o, dto.condicionCobro(), dto.motivoCobertura(), usuario);
        return aDtoConFacturacion(ordenRepository.save(o), tarifaContrato(o));
    }

    private void aplicarCobertura(OrdenTrabajo o, OrdenTrabajo.CondicionCobro condicion, String motivo, String usuario) {
        if (condicion == null) { condicion = o.getCondicionCobro(); motivo = o.getMotivoCobertura(); }
        String limpio = vacioANulo(motivo);
        if (condicion != OrdenTrabajo.CondicionCobro.FACTURABLE) {
            if (limpio == null || limpio.length() < 5 || limpio.length() > 300)
                throw new IllegalArgumentException("Explique la cobertura o el motivo de no cobrar (5 a 300 caracteres).");
            if (condicion == OrdenTrabajo.CondicionCobro.GARANTIA && o.getEquipo() == null && o.getVenta() == null)
                throw new IllegalArgumentException("Vincule el equipo instalado o la venta que respalda la garantía.");
            if (condicion == OrdenTrabajo.CondicionCobro.INCLUIDO && o.getVenta() == null && o.getMantenimientoId() == null)
                throw new IllegalArgumentException("Vincule la venta o visita de mantenimiento que incluye esta atención.");
        } else limpio = null;
        if (condicion == o.getCondicionCobro() && Objects.equals(limpio, o.getMotivoCobertura())) return;
        o.setCondicionCobro(condicion);
        o.setMotivoCobertura(limpio);
        o.setCoberturaPor(usuario);
        o.setCoberturaFecha(java.time.LocalDateTime.now());
    }

    private VentaResponseDTO facturarVisitaDeContrato(OrdenTrabajo orden, OrdenDTO.Facturacion dto,
                                                    OrdenDTO.TarifaContrato tarifa, String vendedorId, String vendedorNombre) {
        validarItemDeVisita(dto);
        OrdenDTO.ItemFactura item = dto.items().getFirst();
        return ventaService.registrarVisitaDeContrato(orden.getCliente().getId(), item.productoId(),
                tarifa.montoSinIgv(), tarifa.moneda(), dto.tipoPago(), dto.diasCredito(), dto.tipoCambio(),
                vendedorId, vendedorNombre,dto.clasificacionDetraccion(),dto.trabajoContratado());
    }

    private void validarItemDeVisita(OrdenDTO.Facturacion dto) {
        if (dto.items().size() != 1) {
            throw new IllegalArgumentException("Seleccione un servicio para facturar esta visita de contrato.");
        }
        OrdenDTO.ItemFactura item = dto.items().getFirst();
        if (!Integer.valueOf(1).equals(item.cantidad())
                || (item.descuentoPorcentaje() != null && item.descuentoPorcentaje().signum() != 0)) {
            throw new IllegalArgumentException("La visita de contrato se factura por una unidad al importe pactado.");
        }
    }

    private VentaResponseDTO facturarPorCatalogo(OrdenTrabajo o, OrdenDTO.Facturacion dto, String vendedorId, String vendedorNombre) {
        for (OrdenDTO.ItemFactura item : dto.items()) {
            Producto p = productoService.obtenerPorId(item.productoId());
            if (!p.esServicio()) {
                throw new IllegalArgumentException("'" + p.getNombre() + "' no es un servicio: la orden se factura con mano de obra "
                        + "(sector SERVICIO); los materiales ya se descontaron del stock al cerrarla.");
            }
        }
        return ventaService.registrarVentaDirecta(
                o.getCliente().getId(),
                dto.items().stream().map(i -> new VentaService.ItemVentaDTO(i.productoId(), i.cantidad(), i.descuentoPorcentaje())).toList(),
                dto.tipoPago(), dto.diasCredito(), dto.moneda(), dto.tipoCambio(), vendedorId, vendedorNombre,
                null,null,null,dto.clasificacionDetraccion(),dto.trabajoContratado());
    }

    /** Fachada para Rentabilidad: órdenes REALIZADAS en el periodo, con sus materiales. */
    @Transactional(readOnly = true)
    public List<OrdenTrabajo> realizadasEntre(LocalDate desde, LocalDate hasta) {
        return ordenRepository.realizadasEntre(desde, hasta);
    }

    /** Fachada para el kardex: materiales del producto usados en órdenes REALIZADAS. */
    @Transactional(readOnly = true)
    public List<MaterialOrden> materialesUsadosDeProducto(Long productoId) {
        return ordenRepository.materialesUsadosDeProducto(productoId);
    }

    // ── Ayudas ──────────────────────────────────────────────────

    /**
     * Agenda: un técnico no tiene dos visitas que se crucen el mismo día (409 con la orden que choca).
     * Solo se compara entre órdenes PROGRAMADAS que tienen hora; sin hora no hay cruce que detectar.
     */
    private void validarHorario(OrdenTrabajo o) {
        Integer inicio = o.minutoInicio();
        if (inicio == null) return;
        int fin = inicio + o.duracion();
        if (fin > 24 * 60) {
            throw new IllegalArgumentException("La visita terminaría después de medianoche: revise la hora o la duración.");
        }
        bloquearHorario(o.getFechaProgramada(), o.getTecnico());
        for (OrdenTrabajo otra : ordenRepository.programadasDelTecnico(o.getTecnico(), o.getFechaProgramada())) {
            if (otra.getId().equals(o.getId()) || otra.minutoInicio() == null) continue;
            int otraInicio = otra.minutoInicio();
            int otraFin = otraInicio + otra.duracion();
            if (inicio < otraFin && otraInicio < fin) {
                throw new ReglaNegocioException(o.getTecnico() + " ya tiene la orden #" + otra.getId() + " ("
                        + otra.getCliente().getNombreORazonSocial() + ") el " + otra.getFechaProgramada() + " de "
                        + otra.getHoraInicio() + " a " + hhmm(otraFin) + ". Elija otra hora u otro técnico.");
            }
        }
    }

    private void bloquearHorario(LocalDate fecha, String tecnico) {
        String clave = fecha + "|" + tecnico.trim();
        String bloquear = "UPDATE RESERVAS_AGENDA SET CLAVE = CLAVE WHERE CLAVE = LOWER(?)";
        if (jdbc.update(bloquear, clave) == 0) {
            try {
                jdbc.update("INSERT INTO RESERVAS_AGENDA (CLAVE) VALUES (LOWER(?))", clave);
            } catch (DuplicateKeyException otraReservaCreoLaFila) {
                // La otra transacción creó la fila. El UPDATE espera su turno antes de consultar la agenda.
                jdbc.update(bloquear, clave);
            }
        }
    }

    private static String hhmm(int minutos) {
        return String.format("%02d:%02d", minutos / 60, minutos % 60);
    }

    /** Agenda de técnicos: órdenes no canceladas entre dos fechas (máximo 6 semanas). */
    @Transactional(readOnly = true)
    public List<OrdenDTO.Response> agenda(LocalDate desde, LocalDate hasta) {
        if (desde.isAfter(hasta)) {
            throw new IllegalArgumentException("La fecha 'desde' no puede ser posterior a 'hasta'.");
        }
        if (desde.plusDays(42).isBefore(hasta)) {
            throw new IllegalArgumentException("La agenda muestra hasta 6 semanas a la vez.");
        }
        return ordenRepository.agenda(desde, hasta).stream().map(this::aDto).toList();
    }

    private void aplicar(OrdenTrabajo o, OrdenDTO.Request dto) {
        Cliente cliente = clienteService.obtenerPorId(dto.clienteId());
        SedeCliente sede = dto.sedeId() != null ? sedeService.obtenerDeCliente(cliente.getId(), dto.sedeId()) : null;

        Venta venta = null;
        if (dto.ventaId() != null) {
            venta = ventaService.obtenerPorIdPublico(dto.ventaId());
            if (!venta.getCliente().getId().equals(cliente.getId())) {
                throw new IllegalArgumentException("La venta #" + venta.getId() + " es de otro cliente.");
            }
            if (venta.getEstado() == Venta.EstadoVenta.ANULADA) {
                throw new ReglaNegocioException("La venta #" + venta.getId() + " está ANULADA.");
            }
        }

        EquipoInstalado equipo = dto.equipoId() != null ? equipoService.obtenerDeCliente(dto.equipoId(), cliente.getId()) : null;
        if (equipo != null && equipo.getEstado() == EquipoInstalado.Estado.RETIRADO) {
            throw new ReglaNegocioException("El equipo #" + equipo.getId() + " está RETIRADO.");
        }

        if (dto.mantenimientoId() != null) {
            if (dto.tipo() != OrdenTrabajo.Tipo.MANTENIMIENTO) {
                throw new IllegalArgumentException("Una orden que ejecuta una visita de mantenimiento es de tipo MANTENIMIENTO.");
            }
            Mantenimiento m = mantenimientoService.obtenerPendienteDeCliente(dto.mantenimientoId(), cliente.getId());
            boolean otraOrden = !dto.mantenimientoId().equals(o.getMantenimientoId())
                    && ordenRepository.existsByMantenimientoIdAndEstado(dto.mantenimientoId(), OrdenTrabajo.Estado.PROGRAMADA);
            if (otraOrden) {
                throw new ReglaNegocioException("La visita de mantenimiento #" + dto.mantenimientoId() + " ya tiene una orden programada.");
            }
            if (equipo == null && m.getEquipo() != null) {
                equipo = m.getEquipo();
            }
            if (sede == null && m.getEquipo() != null && m.getEquipo().getSede() != null) {
                sede = m.getEquipo().getSede();
            } else if (sede == null && m.getContrato() != null && m.getContrato().getSede() != null) {
                sede = m.getContrato().getSede();
            }
        }

        o.setTipo(dto.tipo());
        o.setCliente(cliente);
        o.setSede(sede);
        o.setVenta(venta);
        o.setEquipo(equipo);
        o.setMantenimientoId(dto.mantenimientoId());
        o.setFechaProgramada(dto.fechaProgramada());
        o.setTecnico(dto.tecnico().trim());
        o.setHoraInicio(vacioANulo(dto.horaInicio()));
        o.setDuracionMinutos(dto.duracionMinutos());
        validarHorario(o);
        o.setDescripcion(dto.descripcion().trim());
        String direccion = vacioANulo(dto.direccion());
        if (direccion == null) {
            direccion = sede != null && sede.getDireccion() != null ? sede.getDireccion() : cliente.getDireccion();
        }
        o.setDireccion(direccion);
    }

    private OrdenTrabajo programada(Long id, String accion) {
        OrdenTrabajo o = ordenRepository.bloquear(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Orden de trabajo no encontrada: " + id));
        if (o.getEstado() != OrdenTrabajo.Estado.PROGRAMADA) {
            throw new ReglaNegocioException("No se puede " + accion + " la orden #" + id + ": está " + o.getEstado() + ".");
        }
        return o;
    }

    private OrdenTrabajo bloquearParaCambiar(Long id, String accion, Long nuevaVisita) {
        // Ambas agendas toman primero las visitas y después la orden.
        Long visitaActual = ordenRepository.visitaVinculada(id);
        Stream.of(visitaActual, nuevaVisita).filter(Objects::nonNull).distinct().sorted()
                .forEach(mantenimientoService::bloquearVisita);
        OrdenTrabajo orden = programada(id, accion);
        if (!Objects.equals(orden.getMantenimientoId(), visitaActual)) {
            throw new ReglaNegocioException("Cambió la visita de la orden #" + id + ". Actualice la pantalla e inténtelo de nuevo.");
        }
        return orden;
    }

    private OrdenTrabajo buscar(Long id) {
        return ordenRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Orden de trabajo no encontrada: " + id));
    }

    private OrdenDTO.Response aDto(OrdenTrabajo o) {
        return aDto(o, null);
    }

    private OrdenDTO.Response aDto(OrdenTrabajo o, OrdenDTO.TarifaContrato tarifa) {
        return aDto(o, tarifa, List.of());
    }

    private OrdenDTO.Response aDtoConFacturacion(OrdenTrabajo o, OrdenDTO.TarifaContrato tarifa) {
        Long ventaActual = o.getVentaFacturadaId();
        if (ventaActual == null) return aDto(o, tarifa);
        return aDto(o, tarifa, ventaService.ventasAnuladasDeOrden(o.getId(), ventaActual));
    }

    private OrdenDTO.Response aDto(OrdenTrabajo o, OrdenDTO.TarifaContrato tarifa, List<Long> anuladas) {
        boolean actualAnulada = o.getVentaFacturadaId() != null && anuladas.contains(o.getVentaFacturadaId());
        return OrdenDTO.Response.desdeEntidad(o,
                o.getTipo() == OrdenTrabajo.Tipo.INSTALACION ? equipoService.deOrden(o.getId()) : List.of(),
                tarifa, actualAnulada, anuladas);
    }

    private OrdenDTO.TarifaContrato tarifaContrato(OrdenTrabajo orden) {
        if (orden.getMantenimientoId() == null) return null;
        var contrato = mantenimientoService.contratoDeVisita(orden.getMantenimientoId());
        return contrato == null ? null : new OrdenDTO.TarifaContrato(contrato.getId(), contrato.getMontoVisita(), contrato.getMoneda());
    }

    private static String vacioANulo(String texto) {
        return texto == null || texto.isBlank() ? null : texto.trim();
    }
}
