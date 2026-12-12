package com.bomerp.cobranza.cobro.service;

import com.bomerp.clientes.cliente.service.ClienteService;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.cobranza.cobro.dto.CobroRequestDTO;
import com.bomerp.cobranza.cobro.dto.CobroResponseDTO;
import com.bomerp.cobranza.cobro.dto.CuentaPorCobrarDTO;
import com.bomerp.cobranza.cobro.dto.PagadoDeVentaDTO;
import com.bomerp.cobranza.cobro.entity.Cobro;
import com.bomerp.cobranza.cobro.entity.Abono;
import com.bomerp.cobranza.cobro.repository.CobroRepository;
import com.bomerp.config.RecursoNoEncontradoException;
import com.bomerp.config.ReglaNegocioException;

import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.venta.service.ComprobantesDeVenta;
import com.bomerp.ventas.venta.service.VentaService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Cobranza: pagos de ventas a crédito y constancias, también de ventas al contado.
 * Saldo de una venta = total − suma de sus abonos. Cuando el saldo llega a 0,
 * la venta pasa a PAGADO (vía la fachada de Ventas).
 */
@Service
@Transactional
@Slf4j
public class CobranzaService implements com.bomerp.ventas.venta.service.VencimientosDeVenta {
    @Override @Transactional(readOnly=true)
    public BigDecimal pagoDirectoHasta(Long ventaId,LocalDate fecha) {
        return cobroRepository.totalDirectoHasta(ventaId,fecha);
    }
    @Override @Transactional(readOnly=true)
    public Map<Long,BigDecimal> pagosDeVentas(List<Venta> ventas) {
        var pagos=cobradoPorVenta(ventas);
        var directos=ventas.isEmpty()?Set.<Long>of():new HashSet<>(cobroRepository.ventasConCobrosDirectos(ventas.stream().map(Venta::getId).toList()));
        for(var v:ventas) if(v.getTipoPago()==Venta.TipoPago.CONTADO && !directos.contains(v.getId()))
            pagos.merge(v.getId(),v.calcularNetoACobrar().max(BigDecimal.ZERO),BigDecimal::add);
        return pagos;
    }
    @Override @Transactional(readOnly=true)
    public java.util.List<Long> ventasConCuotasVencidas() { return porCobrar(null).stream().filter(c -> c.diasAtraso()>0).map(com.bomerp.cobranza.cobro.dto.CuentaPorCobrarDTO::ventaId).toList(); }

    private final com.bomerp.ventas.tributos.DeduccionTributariaService tributos;
    private final CobroRepository cobroRepository;
    private final VentaService ventaService;
    private final ClienteService clienteService;
    // ADS S10 (Protected Variations): el puerto que define ventas, no la clase concreta de facturacion
    private final ComprobantesDeVenta comprobantesDeVenta;

    public CobranzaService(CobroRepository cobroRepository, VentaService ventaService,
                           ClienteService clienteService, ComprobantesDeVenta comprobantesDeVenta,
                           com.bomerp.ventas.tributos.DeduccionTributariaService tributos) {
        this.tributos = tributos;
        this.cobroRepository = cobroRepository;
        this.ventaService = ventaService;
        this.clienteService = clienteService;
        this.comprobantesDeVenta = comprobantesDeVenta;
    }

    /** Movimiento histórico validado por la revisión de importación. Nunca acredita constancias. */
    public Cobro guardarImportado(Cobro cobro) {
        if (cobro.getMetodoPago().esDeduccion() || cobro.getAbonos().isEmpty()
                || cobro.getAbonos().stream().anyMatch(a -> !a.getVenta().esImportada()))
            throw new ReglaNegocioException("El pago importado debe corresponder a ventas históricas y ser dinero recibido por JD.");
        return cobroRepository.saveAndFlush(cobro);
    }

    /** Ventas con saldo pendiente (de un cliente o de todos), primero las que vencen antes. */
    @Transactional(readOnly = true)
    public List<CuentaPorCobrarDTO> porCobrar(Long clienteId) {
        if (clienteId != null) {
            clienteService.obtenerPorId(clienteId);   // 404 si no existe
        }
        List<Venta> ventas = ventaService.listarPendientesDeCobro(clienteId);
        Map<Long, BigDecimal> cobrado = pagosDeVentas(ventas);
        Map<Long, BigDecimal> deducido = deduccionesPorVenta(ventas);
        LocalDate hoy = LocalDate.now();
        return ventas.stream()
                .map(v -> {
                    BigDecimal pagado = cobrado.getOrDefault(v.getId(), BigDecimal.ZERO);
                    var cuotas=v.saldoCuotas(pagado.subtract(deducido.getOrDefault(v.getId(),BigDecimal.ZERO)),hoy);
                    LocalDate limite=cuotas.stream().filter(c -> c.pendiente().signum()>0).map(Venta.CuotaSaldo::vencimiento).findFirst().orElse(v.getFechaLimitePago());
                    long atraso = limite != null && limite.isBefore(hoy)
                            ? ChronoUnit.DAYS.between(limite, hoy) : 0;
                    BigDecimal saldo = v.calcularTotalExigible().subtract(pagado);
                    BigDecimal deduccionPendiente = deduccionPendiente(v, deducido.getOrDefault(v.getId(), BigDecimal.ZERO));
                    return new CuentaPorCobrarDTO(
                            v.getId(),
                            comprobantesDeVenta.numeroComprobanteDeVenta(v.getId()).orElse(null),
                            v.getCliente().getId(),
                            v.getCliente().getNombreORazonSocial(),
                            v.getFechaVenta(),
                            limite,
                            atraso,
                            v.getMoneda().name(),
                            v.calcularTotal(),
                            pagado,
                            saldo,
                            v.getTipoDeduccion().name(),
                            v.getMontoDeduccion(),
                            deduccionPendiente,
                            saldo.subtract(deduccionPendiente).max(BigDecimal.ZERO),
                            v.getTipoDeduccion() == Venta.TipoDeduccion.DETRACCION ? v.detraccionEnSoles() : null,
                            v.getTipoCambio(), v.getCreditoDevoluciones(),cuotas);
                })
                .filter(c -> c.saldo().signum() > 0)
                .sorted(Comparator.comparing(CuentaPorCobrarDTO::fechaLimitePago,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CobroResponseDTO> historial(Long clienteId, Long ventaId) {
        return cobroRepository.buscar(clienteId, ventaId).stream().map(CobroResponseDTO::desdeEntidad).toList();
    }

    /**
     * Registra un pago y lo reparte entre las ventas indicadas.
     *
     * Reglas: cada venta es del mismo cliente y moneda del pago, está REGISTRADA y sin pagar,
     * aparece una sola vez y el abono no supera su saldo. Fecha: hoy por defecto, nunca futura
     * ni anterior a la venta. El mismo N° de operación (con el mismo método) no se registra dos veces.
     *
     * @param usuario preferred_username del token de quien registra (no viene del request)
     */
    public CobroResponseDTO registrar(CobroRequestDTO dto, String usuario) {
        Cliente cliente = clienteService.obtenerPorId(dto.clienteId());
        LocalDate fecha = dto.fecha() != null ? dto.fecha() : LocalDate.now();
        if (fecha.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha del cobro no puede ser futura.");
        }

        Cobro cobro = new Cobro();
        cobro.setCliente(cliente);
        cobro.setFecha(fecha);
        cobro.setMoneda(dto.moneda());
        cobro.setMetodoPago(dto.metodoPago());
        cobro.setReferencia(vacioANulo(dto.referencia()));
        cobro.setNotas(vacioANulo(dto.notas()));
        cobro.setRegistradoPor(usuario);
        if (dto.metodoPago().esDeduccion() && cobro.getReferencia() == null) {
            throw new IllegalArgumentException(dto.metodoPago() == Cobro.MetodoPago.DETRACCION
                    ? "Indique el N° de la constancia de depósito de la detracción."
                    : "Indique el N° del comprobante de retención.");
        }

        // El mismo voucher (método + N° de operación) no entra dos veces
        if (cobro.getReferencia() != null) {
            cobroRepository.vigentesConReferencia(dto.metodoPago(), cobro.getReferencia()).stream().findFirst()
                    .ifPresent(previo -> {
                        throw new ReglaNegocioException("El N° de operación " + cobro.getReferencia() + " ("
                                + dto.metodoPago() + ") ya se registró en el cobro #" + previo.getId() + " del "
                                + previo.getFecha() + ". Si es otro pago, revise el número; si el anterior estaba mal, anúlelo primero.");
                    });
        }

        Set<Long> vistas = new HashSet<>();
        Map<Long, BigDecimal> saldosFinales = new HashMap<>();
        // Las ventas se bloquean en orden de id: dos cobros simultáneos a la misma venta no pueden
        // superar juntos el saldo (el segundo espera y ve el abono del primero)
        dto.abonos().stream().map(CobroRequestDTO.AbonoDTO::ventaId).distinct().sorted()
                .forEach(ventaService::obtenerParaCobro);
        if (dto.metodoPago() == Cobro.MetodoPago.RETENCION) {
            validarGrupoRetencion(dto);
            cobro.setTipoCambioRetencion(dto.moneda() == Venta.Moneda.SOLES ? BigDecimal.ONE : dto.tipoCambioRetencion());
        }
        for (CobroRequestDTO.AbonoDTO abono : dto.abonos()) {
            if (!vistas.add(abono.ventaId())) {
                throw new IllegalArgumentException("La venta #" + abono.ventaId() + " está repetida en el cobro.");
            }
            Venta venta = ventaService.obtenerPorIdPublico(abono.ventaId());
            BigDecimal monto = abono.monto().setScale(2, RoundingMode.HALF_UP);
            validarAbono(venta, cliente, dto.moneda(), monto, dto.metodoPago());
            if (dto.metodoPago().esDeduccion()) {
                if (dto.metodoPago() == Cobro.MetodoPago.RETENCION) {
                    validarRetencion(venta, abono, monto);
                } else {
                    validarDeduccion(venta, dto.metodoPago(), monto);
                }
            }
            if (fecha.isBefore(venta.getFechaVenta())) {
                throw new IllegalArgumentException("La fecha del cobro (" + fecha + ") es anterior a la venta #"
                        + venta.getId() + " (" + venta.getFechaVenta() + ").");
            }

            BigDecimal saldo = venta.calcularTotalExigible().subtract(pagadoDe(venta)).max(BigDecimal.ZERO);
            if (monto.compareTo(saldo) > 0) {
                throw new ReglaNegocioException("El abono de " + monto + " supera el saldo de la venta #"
                        + venta.getId() + " (" + saldo + " " + venta.getMoneda() + ").");
            }
            cobro.abonar(venta, monto, dto.metodoPago() == Cobro.MetodoPago.RETENCION ? abono.baseRetencion() : null);   // ADR-007: el cobro crea el abono y suma su total
            saldosFinales.put(venta.getId(), saldo.subtract(monto));
        }
        Cobro guardado = cobroRepository.save(cobro);

        // Las ventas que quedaron en 0 pasan a PAGADO
        saldosFinales.forEach((ventaId, saldo) -> {
            if (saldo.signum() == 0 && ventaService.obtenerPorIdPublico(ventaId).getEstadoPago()!=Venta.EstadoPago.PAGADO) {
                ventaService.marcarComoPagada(ventaId);
            } else if (saldo.signum()>0 && ventaService.obtenerPorIdPublico(ventaId).getEstadoPago() == Venta.EstadoPago.PAGADO) {
                ventaService.volverAPendiente(ventaId);
            }
        });
        log.info("Cobro {} registrado: {} {} de {} en {} venta(s)", guardado.getId(), guardado.getMontoTotal(), dto.moneda(),
                cliente.getNombreORazonSocial(), saldosFinales.size());
        return CobroResponseDTO.desdeEntidad(guardado);
    }

    /**
     * Anula un cobro mal registrado (monto o venta equivocados, pago duplicado, cheque rechazado).
     *
     * El cobro no se borra: queda ANULADO con fecha, motivo y usuario, y deja de contar en el
     * saldo de sus ventas; las que estaban PAGADAS por él vuelven a PENDIENTE. No se anula un cobro
     * de una venta ya anulada: ese dinero se resuelve en Devoluciones.
     *
     * @param usuario preferred_username del token de quien anula
     */
    public CobroResponseDTO anular(Long cobroId, String motivo, String usuario) {
        Cobro cobro = cobroRepository.findById(cobroId)
                .orElseThrow(() -> new RecursoNoEncontradoException("No existe el cobro #" + cobroId));
        if (cobro.getEstado() == Cobro.Estado.ANULADO) {
            throw new ReglaNegocioException("El cobro #" + cobroId + " ya fue anulado el " + cobro.getFechaAnulacion() + ".");
        }
        String motivoLimpio = vacioANulo(motivo);
        if (motivoLimpio == null || motivoLimpio.length() < 5) {
            throw new IllegalArgumentException("Indique el motivo de la anulación (al menos 5 caracteres).");
        }
        for (Abono detalle : cobro.getAbonos()) {
            if (detalle.getVenta().getCreditoDevoluciones().signum() > 0) {
                throw new ReglaNegocioException("Este cobro tiene una venta con devoluciones parciales. Revise sus reembolsos antes de corregir el pago.");
            }
            if (detalle.getVenta().getEstado() == Venta.EstadoVenta.ANULADA) {
                throw new ReglaNegocioException("El cobro #" + cobroId + " abonó a la venta #" + detalle.getVenta().getId()
                        + ", que ya está ANULADA: ese dinero se resuelve en Cobranza › Devoluciones.");
            }
        }

        cobro.setEstado(Cobro.Estado.ANULADO);
        cobro.setFechaAnulacion(LocalDate.now());
        cobro.setMotivoAnulacion(motivoLimpio);
        cobro.setAnuladoPor(usuario);
        Cobro guardado = cobroRepository.save(cobro);

        // Sin este abono, ninguna de sus ventas queda cubierta: las que estaban PAGADAS vuelven a PENDIENTE
        for (Abono detalle : guardado.getAbonos()) {
            if (detalle.getVenta().getEstadoPago() == Venta.EstadoPago.PAGADO) {
                ventaService.volverAPendiente(detalle.getVenta().getId());
            }
        }
        log.info("Cobro {} anulado por {}: {}", cobroId, usuario, motivoLimpio);
        return CobroResponseDTO.desdeEntidad(guardado);
    }

    /**
     * Importe aplicado: movimientos vigentes más el neto declarado al contado,
     * cuando no existe un cobro directo. La constancia nunca se presume pagada.
     */
    @Transactional(readOnly = true)
    public BigDecimal pagadoDe(Venta venta) {
        return pagadoDe(venta.getId(), venta.calcularTotal(), venta.getTipoPago() == Venta.TipoPago.CONTADO,
                venta.getTipoPago() == Venta.TipoPago.CONTADO ? venta.calcularNetoACobrar() : BigDecimal.ZERO);
    }

    /** Lo mismo, con los datos que trae VentaAnuladaEvent (ADR-008): sin volver a leer la venta. */
    @Transactional(readOnly = true)
    public BigDecimal pagadoDe(Long ventaId, BigDecimal total, boolean pagada) {
        return pagadoDe(ventaId,total,pagada,pagada?total:BigDecimal.ZERO);
    }

    /** El evento lleva el neto declarado para no volver a consultar la venta. */
    @Transactional(readOnly = true)
    public BigDecimal pagadoDe(Long ventaId, BigDecimal total, boolean pagada, BigDecimal contadoDeclarado) {
        BigDecimal cobrado = cobroRepository.totalCobradoDeVenta(ventaId);
        if (contadoDeclarado != null && contadoDeclarado.signum()>0
                && !cobroRepository.ventasConCobrosDirectos(List.of(ventaId)).contains(ventaId)) {
            return cobrado.add(contadoDeclarado);
        }
        return cobrado;
    }

    @Transactional(readOnly = true)
    public PagadoDeVentaDTO pagadoDeVenta(Long ventaId) {
        Venta venta = ventaService.obtenerPorIdPublico(ventaId);
        return new PagadoDeVentaDTO(venta.getId(), venta.getMoneda().name(), pagadoDe(venta));
    }

    @org.springframework.context.event.EventListener
    public void alDevolverParcial(com.bomerp.ventas.venta.event.DevolucionParcialEvent evento) {
        BigDecimal pagado = pagadoDe(evento.ventaId(), evento.totalOriginal(), evento.contado(),evento.contadoDeclarado());
        if (pagado.compareTo(evento.totalExigible()) >= 0 && ventaService.obtenerPorIdPublico(evento.ventaId()).getEstadoPago() != Venta.EstadoPago.PAGADO) ventaService.marcarComoPagada(evento.ventaId());
    }

    /** Saldo pendiente de una venta (fachada para Reportes). */
    @Transactional(readOnly = true)
    public BigDecimal saldoDe(Venta venta) {
        return venta.calcularTotalExigible().subtract(pagadoDe(venta)).max(BigDecimal.ZERO);
    }

    private static void validarAbono(Venta venta, Cliente cliente, Venta.Moneda moneda, BigDecimal monto, Cobro.MetodoPago metodo) {
        if (venta.getEstado() == Venta.EstadoVenta.ANULADA) {
            throw new ReglaNegocioException("La venta #" + venta.getId() + " está ANULADA: no se cobra.");
        }
        if (venta.getTipoPago() == Venta.TipoPago.CONTADO && !metodo.esDeduccion()) {
            throw new ReglaNegocioException("El pago directo de la venta al contado #" + venta.getId() + " ya fue declarado. Solo puede acreditar la constancia pendiente.");
        }
        if (!venta.getCliente().getId().equals(cliente.getId())) {
            throw new IllegalArgumentException("La venta #" + venta.getId() + " no es de "
                    + cliente.getNombreORazonSocial() + ".");
        }
        if (venta.getMoneda() != moneda) {
            throw new IllegalArgumentException("La venta #" + venta.getId() + " está en " + venta.getMoneda()
                    + " y el cobro en " + moneda + ": registre un cobro por cada moneda.");
        }
        if (monto.signum() <= 0) {
            throw new IllegalArgumentException("El monto abonado debe ser mayor que 0.");
        }
    }

    /**
     * Una constancia de detracción o un comprobante de retención solo se registra en una venta que tiene
     * esa deducción, y por no más de lo que falta acreditar de ella.
     */
    private void validarGrupoRetencion(CobroRequestDTO dto) {
        if (dto.abonos().stream().map(CobroRequestDTO.AbonoDTO::ventaId).distinct().count() != dto.abonos().size()) {
            throw new IllegalArgumentException("Una venta esta repetida en el cobro.");
        }
        BigDecimal cambio = dto.moneda() == Venta.Moneda.SOLES ? BigDecimal.ONE : dto.tipoCambioRetencion();
        if (cambio == null || cambio.signum() <= 0) {
            throw new IllegalArgumentException("Indique el tipo de cambio venta SBS de la fecha del pago para la retencion.");
        }
        BigDecimal operaciones = BigDecimal.ZERO;
        for (var abono : dto.abonos()) {
            Venta venta = ventaService.obtenerPorIdPublico(abono.ventaId());
            String numero = comprobantesDeVenta.numeroComprobanteDeVenta(venta.getId()).orElse("");
            if (!tributos.admiteRetencion(venta) || !numero.startsWith("F")) {
                throw new ReglaNegocioException("La venta #" + venta.getId()
                        + " no tiene una retencion historica registrada; esta funcion no se aplica a ventas nuevas.");
            }
            operaciones = operaciones.add(venta.calcularTotal());
        }
        if (operaciones.multiply(cambio).compareTo(tributos.umbralSoles()) <= 0) {
            throw new ReglaNegocioException("Las facturas involucradas no superan el umbral de retencion en soles.");
        }
    }

    private void validarRetencion(Venta venta, CobroRequestDTO.AbonoDTO abono, BigDecimal monto) {
        BigDecimal base = abono.baseRetencion();
        if (base == null || base.signum() <= 0 || base.compareTo(venta.calcularTotal()) > 0) {
            throw new IllegalArgumentException("Indique el importe bruto del pago sujeto a retencion para la venta #" + venta.getId());
        }
        if (base.scale() > 2) throw new IllegalArgumentException("El importe bruto admite hasta dos decimales.");
        BigDecimal porcentajeHistorico = venta.getPorcentajeDeduccion() != null ? venta.getPorcentajeDeduccion() : tributos.porcentajeRetencion();
        BigDecimal esperado = base.multiply(porcentajeHistorico).movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
        if (monto.compareTo(esperado) != 0) {
            throw new ReglaNegocioException("La retencion del pago de " + base + " debe ser " + esperado + ".");
        }
        BigDecimal registrada = deduccionesPorVenta(List.of(venta)).getOrDefault(venta.getId(), BigDecimal.ZERO);
        BigDecimal maximo = venta.getMontoDeduccion() != null ? venta.getMontoDeduccion()
                : venta.calcularTotal().multiply(porcentajeHistorico).movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
        if (registrada.add(monto).compareTo(maximo) > 0) {
            throw new ReglaNegocioException("La retencion acumulada supera la prevista para la venta #" + venta.getId());
        }
    }

    private void validarDeduccion(Venta venta, Cobro.MetodoPago metodo, BigDecimal monto) {
        Venta.TipoDeduccion esperado = metodo == Cobro.MetodoPago.DETRACCION
                ? Venta.TipoDeduccion.DETRACCION : Venta.TipoDeduccion.RETENCION;
        if (venta.getTipoDeduccion() != esperado) {
            throw new IllegalArgumentException("La venta #" + venta.getId() + " no tiene "
                    + (esperado == Venta.TipoDeduccion.DETRACCION ? "detracción" : "retención")
                    + (venta.getTipoDeduccion() == Venta.TipoDeduccion.NINGUNA ? "." : " (tiene " + venta.getTipoDeduccion() + ")."));
        }
        BigDecimal registrada = deduccionesPorVenta(List.of(venta)).getOrDefault(venta.getId(), BigDecimal.ZERO);
        BigDecimal pendiente = deduccionPendiente(venta, registrada);
        if (monto.compareTo(pendiente) > 0) {
            throw new ReglaNegocioException("La " + (esperado == Venta.TipoDeduccion.DETRACCION ? "detracción" : "retención")
                    + " pendiente de la venta #" + venta.getId() + " es " + pendiente + " " + venta.getMoneda()
                    + " y se intenta registrar " + monto + ".");
        }
    }

    /** Parte de la detracción o retención que todavía no se acreditó (0 si la venta no tiene). */
    private static BigDecimal deduccionPendiente(Venta venta, BigDecimal registrada) {
        if (venta.getMontoDeduccion() == null || venta.getTipoDeduccion() == Venta.TipoDeduccion.NINGUNA) {
            return BigDecimal.ZERO;
        }
        return venta.getMontoDeduccion().subtract(registrada).max(BigDecimal.ZERO);
    }

    private Map<Long, BigDecimal> deduccionesPorVenta(List<Venta> ventas) {
        Map<Long, BigDecimal> mapa = new HashMap<>();
        if (ventas.isEmpty()) {
            return mapa;
        }
        for (Object[] fila : cobroRepository.deduccionesRegistradasPorVenta(ventas.stream().map(Venta::getId).toList())) {
            mapa.put((Long) fila[0], (BigDecimal) fila[1]);
        }
        return mapa;
    }

    private Map<Long, BigDecimal> cobradoPorVenta(List<Venta> ventas) {
        Map<Long, BigDecimal> mapa = new HashMap<>();
        if (ventas.isEmpty()) {
            return mapa;
        }
        for (Object[] fila : cobroRepository.totalesCobradosPorVenta(ventas.stream().map(Venta::getId).toList())) {
            mapa.put((Long) fila[0], (BigDecimal) fila[1]);
        }
        return mapa;
    }

    private static String vacioANulo(String texto) {
        return texto == null || texto.isBlank() ? null : texto.trim();
    }
}
