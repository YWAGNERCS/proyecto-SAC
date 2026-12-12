package com.bomerp.facturacion.facturacion.service;
import com.bomerp.facturacion.comprobante.dto.ComprobanteResponseDTO;
import com.bomerp.facturacion.notacredito.dto.NotaCreditoResponseDTO;
import com.bomerp.facturacion.serie.service.CorrelativoService;
import com.bomerp.facturacion.pdf.service.GeneradorPdfFacturacionService;
import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.facturacion.comprobante.repository.ComprobanteRepository;
import com.bomerp.facturacion.comprobante.entity.EnvioSunatRegistro;
import com.bomerp.facturacion.comprobante.repository.EnvioSunatRegistroRepository;
import com.bomerp.facturacion.notacredito.entity.NotaCredito;
import com.bomerp.facturacion.notacredito.repository.NotaCreditoRepository;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Optional;

import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.venta.service.ComprobantesDeVenta;
import com.bomerp.ventas.venta.service.VentaService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Slf4j
public class FacturacionService implements ComprobantesDeVenta {
    @Transactional(readOnly = true)
    public java.util.List<Comprobante> comprobantesEntre(java.time.LocalDate desde, java.time.LocalDate hasta) {
        return comprobanteRepository.findByFechaEmisionBetween(desde, hasta);
    }
    @Transactional(readOnly = true)
    public java.util.List<NotaCredito> notasEntre(java.time.LocalDate desde, java.time.LocalDate hasta) {
        return notaCreditoRepository.findByFechaEmisionBetween(desde, hasta);
    }
    public java.util.List<NotaCredito> notasPorIds(java.util.List<Long> ids) {
        return notaCreditoRepository.findAllById(ids);
    }

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;
    private final ComprobanteRepository comprobanteRepository;
    private final VentaService ventaService;
    private final EnvioSunatService envioSunat;
    /** Entrega del comprobante por correo (PDF + XML firmado), con seguimiento en Oracle. */
    private final com.bomerp.facturacion.correo.service.EntregaComprobanteService entrega;
    private final GeneradorPdfFacturacionService generadorPdfFacturacionService;
    private final NotaCreditoRepository notaCreditoRepository;
    private final CorrelativoService correlativoService;
    private final EnvioSunatRegistroRepository registrosEnvio;
    private final com.bomerp.facturacion.ose.integration.OseClient ose;
    private final org.springframework.transaction.support.TransactionTemplate tx;

    /**
     * Series de SGE-JD (app.facturacion.series.*). Si JD ya emite con F001/B001 desde el portal de
     * SUNAT u otro sistema, aquí van otras (p. ej. F002): un mismo número no puede emitirse dos veces.
     */
    @org.springframework.beans.factory.annotation.Value("${app.facturacion.series.factura:F001}")
    private String serieFactura;
    @org.springframework.beans.factory.annotation.Value("${app.facturacion.series.boleta:B001}")
    private String serieBoleta;
    @org.springframework.beans.factory.annotation.Value("${app.facturacion.series.nota-factura:FC01}")
    private String serieNotaFactura;
    @org.springframework.beans.factory.annotation.Value("${app.facturacion.series.nota-boleta:BC01}")
    private String serieNotaBoleta;

    @org.springframework.beans.factory.annotation.Value("${app.empresa.cuenta-detracciones:}")
    private String cuentaDetracciones;

    @org.springframework.beans.factory.annotation.Value("${app.tributos.medio-pago-detraccion:003}")
    private String medioPagoDetraccion = "003";

    @jakarta.annotation.PostConstruct
    void validarMedioPagoDetraccion() {
        if (!java.util.Set.of("001", "003").contains(medioPagoDetraccion)) {
            throw new IllegalArgumentException("El medio de pago de detracción debe ser 001 (depósito) o 003 (transferencia).");
        }
    }

    public FacturacionService(ComprobanteRepository comprobanteRepository, VentaService ventaService, EnvioSunatService envioSunat, com.bomerp.facturacion.correo.service.EntregaComprobanteService entrega, GeneradorPdfFacturacionService generadorPdfFacturacionService, NotaCreditoRepository notaCreditoRepository,
                              CorrelativoService correlativoService, EnvioSunatRegistroRepository registrosEnvio,
                              com.bomerp.facturacion.ose.integration.OseClient ose,
                              org.springframework.transaction.PlatformTransactionManager txManager) {
        this.comprobanteRepository = comprobanteRepository;
        this.ventaService = ventaService;
        this.envioSunat = envioSunat;
        this.entrega = entrega;
        this.generadorPdfFacturacionService = generadorPdfFacturacionService;
        this.notaCreditoRepository = notaCreditoRepository;
        this.correlativoService = correlativoService;
        this.registrosEnvio = registrosEnvio;
        this.ose = ose;
        this.tx = new org.springframework.transaction.support.TransactionTemplate(txManager);
    }

    @Transactional(readOnly=true)
    public boolean existeSerieNumero(String serie,String numero) {
        return comprobanteRepository.existsBySerieAndNumero(serie,numero);
    }
    /** Conserva un documento externo: no reserva serie ni publica eventos de emisión. */
    @Transactional
    public Comprobante guardarImportado(Comprobante comprobante) {
        if (!comprobante.esImportado() || !comprobante.getVenta().esImportada())
            throw new com.bomerp.config.ReglaNegocioException("El comprobante debe pertenecer a una venta histórica.");
        return comprobanteRepository.saveAndFlush(comprobante);
    }

    /** Vincula un XML externo validado a una venta existente, sin volver a emitir ni registrar pagos. */
    @Transactional
    public Comprobante guardarDelPortal(Comprobante c){
        Venta v=ventaService.obtenerParaCobro(c.getVenta().getId());
        if(v.esImportada()||v.getEstado()!=Venta.EstadoVenta.REGISTRADA||!"PORTAL".equals(v.getCanalEmision())||!c.esImportado())
            throw new com.bomerp.config.ReglaNegocioException("Reserve primero la venta para emitir en el portal SUNAT.");
        if(v.getComprobanteId()!=null||comprobanteRepository.findByVentaIdAndReemplazadoFalse(v.getId()).isPresent())
            throw new com.bomerp.config.ReglaNegocioException("La venta ya tiene comprobante.");
        if(comprobanteRepository.existsBySerieAndNumero(c.getSerie(),c.getNumero()))throw new com.bomerp.config.ReglaNegocioException("Ese comprobante ya está vinculado a otra venta.");
        c.setVenta(v);c=comprobanteRepository.saveAndFlush(c);ventaService.asignarComprobante(v.getId(),c.getId());
        return c;
    }

    @Transactional
    public Comprobante emitirComprobanteParaVenta(Long ventaId) {
        Venta venta = ventaService.obtenerParaCobro(ventaId);
        if (venta.esImportada()) throw new com.bomerp.config.ReglaNegocioException("Esta venta es anterior e importada: no se emite otro comprobante.");   // 404 si no existe
        if(venta.getEstado()!=Venta.EstadoVenta.REGISTRADA)throw new com.bomerp.config.ReglaNegocioException("La venta está anulada.");
        if("PORTAL".equals(venta.getCanalEmision()))throw new com.bomerp.config.ReglaNegocioException("Esta venta se emitirá en el portal SUNAT. Vincule su XML para evitar una segunda emisión.");

        // Una venta tiene un solo comprobante vigente (el rechazado con CDR se sustituye con emitirReemplazo)
        if (comprobanteRepository.findByVentaIdAndReemplazadoFalse(ventaId).isPresent()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La venta ya tiene un comprobante emitido.");
        }
        String motivo = ose.motivoParaNoEmitir(venta);
        if (motivo != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Comprobante de la venta #" + ventaId + " por emitir: " + motivo);
        }
        venta.setCanalEmision("SGE");
        return crearComprobante(venta, null);
    }

    /** Registrar la venta no autoriza la emisión. Conservado para llamadas anteriores. */
    @Transactional
    public Optional<Comprobante> emitirAlRegistrar(Long ventaId) {
        // Registrar la venta nunca consume un correlativo ni autoriza un envío.
        return Optional.empty();
    }

    /** Compatibilidad con llamadas anteriores: ninguna tarea emite ventas sin confirmación del usuario. */
    public void emitirVentasPorEmitir() {
        // Los reintentos de documentos ya autorizados siguen en EnvioSunatService.
        // Las ventas sin comprobante requieren una confirmación explícita del usuario.
    }

    /**
     * Comprobante de reemplazo (informe de rechazos SUNAT, D-2 y D-4): SUNAT rechazó el comprobante con
     * constancia (CDR), su número quedó usado y no puede reenviarse. Se emite otro, con número nuevo, fecha
     * de hoy y los datos actuales del cliente (ya corregidos), para la MISMA venta. No se tocan el stock, el
     * cobro ni los mantenimientos de la venta: solo cambia el documento tributario. El rechazado queda como
     * historial, marcado como reemplazado, con su CDR.
     *
     * También para uno que pasó su plazo de envío (3 días, D-6) sin que SUNAT lo registrara: enviarlo ya no le
     * daría validez. Ese número nunca llegó a SUNAT.
     *
     * 409 si el comprobante no tiene un rechazo definitivo ni está fuera de plazo (válido, pendiente o una
     * excepción que todavía se corrige reenviando el mismo número), si ya fue reemplazado o si la venta está
     * anulada (ya no necesita comprobante).
     */
    @Transactional
    public Comprobante emitirReemplazo(Long comprobanteId) {
        Comprobante rechazado = comprobanteRepository.bloquear(comprobanteId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comprobante no encontrado: " + comprobanteId));
        if (rechazado.esImportado()) throw new com.bomerp.config.ReglaNegocioException("Un comprobante importado se gestiona en su sistema de origen.");
        String numero = rechazado.getSerie() + "-" + Integer.parseInt(rechazado.getNumero());
        if (rechazado.isReemplazado()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, numero + " ya fue reemplazado por otro comprobante.");
        }
        boolean fueraDePlazo = rechazado.fueraDePlazo(java.time.LocalDate.now());
        if (!rechazado.rechazoDefinitivo() && !fueraDePlazo && !rechazado.necesitaOtroTipo()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, rechazado.getEstadoSunat().valido()
                    ? numero + " tiene validez ante SUNAT: no se reemplaza. Para anularlo, anule la venta (se emite una nota de crédito)."
                    : numero + " no fue rechazado con constancia de SUNAT: no se reemplaza. Si SUNAT no lo recibió, corrija el dato y reenvíelo con el mismo número.");
        }
        Venta venta = rechazado.getVenta();
        if (venta.getEstado() == Venta.EstadoVenta.ANULADA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La venta #" + venta.getId()
                    + " está anulada: ya no necesita comprobante.");
        }
        String motivo = ose.motivoParaNoEmitir(venta);
        if (motivo != null) {
            // Un reemplazo con número nuevo tampoco podría enviarse: se gastaría otro número
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Todavía no se puede emitir el reemplazo de " + numero + ": " + motivo);
        }
        rechazado.setReemplazado(true);
        comprobanteRepository.saveAndFlush(rechazado);   // antes del nuevo: el índice admite un solo vigente por venta

        Comprobante nuevo = crearComprobante(venta, rechazado);
        log.info("{} ({}) reemplazado por {}-{} en la venta #{}", numero,
                fueraDePlazo ? "fuera del plazo de envío" : "rechazado por SUNAT, código " + rechazado.getEnvio().getCodigo(),
                nuevo.getSerie(), nuevo.getNumero(), venta.getId());
        return nuevo;
    }

    /** Crea el comprobante PENDIENTE de la venta con los datos actuales del cliente y lo programa para SUNAT. */
    private Comprobante crearComprobante(Venta venta, Comprobante reemplazaA) {
        Comprobante comprobante = new Comprobante();
        comprobante.setVenta(venta);
        comprobante.setReemplazaA(reemplazaA);
        comprobante.setTotal(venta.calcularTotal());
        comprobante.fijarReceptor(venta.getCliente());
        comprobante.fijarCondicionesPago(com.bomerp.facturacion.comprobante.entity.CondicionesPagoEmision.calcular(
                venta,ventaService.pagoDirectoHasta(venta,comprobante.getFechaEmision()),comprobante.getFechaEmision()));

        if (venta.getTipoDeduccion() == Venta.TipoDeduccion.DETRACCION) {
            comprobante.setCuentaDetraccionesEmision(cuentaDetracciones != null && !cuentaDetracciones.isBlank()
                    ? cuentaDetracciones.trim() : null);
            comprobante.setMedioPagoDetraccion(medioPagoDetraccion); // Se conserva el medio al emitir.
        }

        if (venta.getCliente().usaRuc()) {
            comprobante.setTipo(Comprobante.TipoComprobante.FACTURA);
            comprobante.setSerie(serieFactura);
        } else {
            comprobante.setTipo(Comprobante.TipoComprobante.BOLETA);
            comprobante.setSerie(serieBoleta);
        }

        // Correlativo por serie: 00000001, 00000002, ... sin saltos ni repetidos (SUNAT)
        comprobante.setNumero(correlativoService.siguiente(comprobante.getSerie()));

        Comprobante comprobanteGuardado = comprobanteRepository.save(comprobante);
        ventaService.asignarComprobante(venta.getId(), comprobanteGuardado.getId());

        // Queda PENDIENTE: se envía a SUNAT cuando la transacción se confirme (EnvioSunatService), así
        // una SUNAT lenta o caída no traba ni deshace la venta; si no responde, se reintenta solo.
        envioSunat.programarComprobante(comprobanteGuardado.getId());
        return comprobanteGuardado;
    }

    /** Reemplazo desde la API: responde con el DTO del comprobante nuevo. */
    @Transactional
    public ComprobanteResponseDTO reemplazar(Long comprobanteId) {
        return ComprobanteResponseDTO.desdeEntidad(emitirReemplazo(comprobanteId));
    }

    /**
     * Emite la nota de crédito que anula el comprobante de una venta.
     * Solo aplica si el comprobante fue ACEPTADO por SUNAT: uno pendiente o rechazado
     * no tiene validez tributaria y no necesita anularse.
     * Es idempotente: si el comprobante ya tiene nota de crédito, devuelve esa misma.
     *
     * @return la nota emitida, o vacío si la venta no tiene comprobante aceptado
     */
    @Transactional
    public Optional<NotaCredito> emitirNotaCreditoPorAnulacion(Long ventaId, String motivo) {
        Optional<Comprobante> comprobante = comprobanteRepository.findByVentaIdAndReemplazadoFalse(ventaId);
        // Un comprobante rechazado no tiene validez: no hay nada que anular ante SUNAT. Uno pendiente
        // sí: la nota se crea ya y sale cuando SUNAT acepte el original (EnvioSunatService).
        if (comprobante.isEmpty() || comprobante.get().getEstadoSunat() == Comprobante.EstadoSunat.RECHAZADO) {
            log.info("Venta {} sin comprobante válido: no requiere nota de crédito", ventaId);
            return Optional.empty();
        }
        Comprobante original = comprobante.get();
        if (original.esImportado()) throw new com.bomerp.config.ReglaNegocioException("Las notas de comprobantes importados se gestionan en su sistema de origen.");
        if (original.getVenta().getCreditoDevoluciones().signum() > 0) {
            throw new com.bomerp.config.ReglaNegocioException("La venta tiene notas parciales: no se puede anular de nuevo el total.");
        }

        Optional<NotaCredito> existente = notaCreditoRepository.findByComprobanteReferencia_Id(original.getId());
        if (existente.isPresent()) {
            return existente;
        }

        NotaCredito nota = new NotaCredito();
        nota.setComprobanteReferencia(original);
        nota.setMotivo(motivo);
        nota.setTotal(original.getTotal());
        nota.setSerie(original.getTipo() == Comprobante.TipoComprobante.FACTURA ? serieNotaFactura : serieNotaBoleta);
        nota.setNumero(correlativoService.siguiente(nota.getSerie()));
        NotaCredito guardada = notaCreditoRepository.save(nota);

        envioSunat.programarNota(guardada.getId());
        log.info("Nota de crédito {}-{} registrada: anula {} (se envía a SUNAT en segundo plano)",
                guardada.getSerie(), guardada.getNumero(), guardada.getNumeroComprobanteReferencia());
        return Optional.of(guardada);
    }

    /** Fachada para Ventas (reportes y Excel): número "SERIE-NUMERO" del comprobante de una venta. */
    @Override
    @Transactional(readOnly = true)
    public Optional<String> numeroComprobanteDeVenta(Long ventaId) {
        return comprobanteRepository.findByVentaIdAndReemplazadoFalse(ventaId).map(c -> c.getSerie() + "-" + c.getNumero());
    }

    /** Número de la nota de crédito que anuló el comprobante de una venta, si existe. */
    @Override
    @Transactional(readOnly = true)
    public Optional<String> numeroNotaCreditoDeVenta(Long ventaId) {
        return comprobanteRepository.findByVentaIdAndReemplazadoFalse(ventaId).flatMap(c -> {
            var referencias=notaCreditoRepository.findAllByComprobanteReferencia_IdOrderByIdAsc(c.getId()).stream()
                    .map(n -> n.getSerie()+"-"+n.getNumero()).collect(java.util.stream.Collectors.joining(", "));
            return referencias.isBlank() ? Optional.empty() : Optional.of(referencias);
        });
    }

    /** PDF del comprobante (factura o boleta) de una venta, para descargarlo. 404 si la venta no tiene comprobante. */
    @Transactional(readOnly = true)
    public PdfComprobante pdfDeVenta(Long ventaId) {
        Comprobante comprobante = comprobanteRepository.findByVentaIdAndReemplazadoFalse(ventaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "La venta #" + ventaId + " no tiene comprobante emitido."));
        if (comprobante.esImportado()) throw new com.bomerp.config.ReglaNegocioException("Use el PDF original del comprobante importado. El XML cargado está disponible para descargar.");
        java.io.File archivo = null;
        try {
            archivo = generadorPdfFacturacionService.generarFacturaPdf(comprobante);
            String nombre = comprobante.getTipo().name() + "_" + comprobante.getSerie() + "-" + comprobante.getNumero() + ".pdf";
            return new PdfComprobante(nombre, java.nio.file.Files.readAllBytes(archivo.toPath()));
        } catch (Exception e) {
            throw new RuntimeException("No se pudo generar el PDF del comprobante: " + e.getMessage(), e);
        } finally {
            if (archivo != null) archivo.delete();   // archivo temporal
        }
    }

    public record PdfComprobante(String nombreArchivo, byte[] contenido) {}

    /** PDF de un comprobante por su id (el mismo que se adjunta al correo), con el nombre del archivo de SUNAT. */
    @Transactional(readOnly = true)
    public PdfComprobante pdfDeComprobante(Long comprobanteId) {
        Comprobante comprobante = comprobanteRepository.findById(comprobanteId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comprobante no encontrado: " + comprobanteId));
        if (comprobante.esImportado()) throw new com.bomerp.config.ReglaNegocioException("Use el PDF original del comprobante importado.");
        try {
            return new PdfComprobante(com.bomerp.facturacion.correo.service.AdjuntosComprobante.nombreBase(empresaRuc(), comprobante) + ".pdf",
                    generadorPdfFacturacionService.generarFacturaPdfBytes(comprobante));
        } catch (Exception e) {
            throw new RuntimeException("No se pudo generar el PDF del comprobante: " + e.getMessage(), e);
        }
    }

    @org.springframework.beans.factory.annotation.Value("${app.empresa.ruc:}")
    private String rucEmpresa;

    private String empresaRuc() {
        return rucEmpresa;
    }

    /** Estado ante SUNAT del comprobante (y su nota de crédito) de cada venta pedida; las que no tienen comprobante no aparecen. */
    @Transactional(readOnly = true)
    public List<com.bomerp.facturacion.comprobante.dto.EstadoSunatVentaDTO> estadosDeVentas(List<Long> ventaIds) {
        if (ventaIds == null || ventaIds.isEmpty()) return List.of();
        List<Comprobante> lista = comprobanteRepository.findByVenta_IdInOrderByIdAsc(ventaIds.stream().limit(200).toList());
        var notas = notaCreditoRepository.findByComprobanteReferencia_IdIn(lista.stream().map(Comprobante::getId).toList())
                .stream().collect(java.util.stream.Collectors.groupingBy(n -> n.getComprobanteReferencia().getId()));
        // Por venta: el vigente y, si hubo reemplazos, los rechazados anteriores (historial de emisiones)
        var reemplazados = lista.stream().filter(Comprobante::isReemplazado)
                .collect(java.util.stream.Collectors.groupingBy(c -> c.getVenta().getId()));
        // Entrega por correo de cada comprobante vigente (una sola consulta para todos)
        var correos = entrega.resumenes(lista.stream().filter(c -> !c.isReemplazado()).toList());
        List<com.bomerp.facturacion.comprobante.dto.EstadoSunatVentaDTO> estados = new java.util.ArrayList<>(lista.stream()
                .filter(c -> !c.isReemplazado())
                .map(c -> com.bomerp.facturacion.comprobante.dto.EstadoSunatVentaDTO.de(c, notas.getOrDefault(c.getId(), List.of()).stream().filter(n -> !n.parcial()).findFirst().orElse(null),
                        reemplazados.getOrDefault(c.getVenta().getId(), List.of()), correos.get(c.getId())).conNotas(notas.getOrDefault(c.getId(), List.of())))
                .toList());
        // Ventas sin comprobante todavía (esperan un dato de JD): se muestran como "por emitir"
        var pedidas = new java.util.HashSet<>(ventaIds);
        comprobanteRepository.ventasPorEmitir().stream().filter(v -> pedidas.contains(v.getId()))
                .forEach(v -> estados.add(com.bomerp.facturacion.comprobante.dto.EstadoSunatVentaDTO.porEmitir(v.getId(),
                        "PORTAL".equals(v.getCanalEmision()) ? "Pendiente de vincular el XML emitido en el portal SUNAT." :
                        java.util.Objects.requireNonNullElse(ose.motivoParaNoEmitir(v), "Pendiente de emitir. Elija SGE-JD o el portal SUNAT."))));
        return estados;
    }

    /**
     * Para la campana: facturas y boletas de ventas vigentes que SUNAT todavía no registró, según su plazo de
     * envío de 3 días (informe D-6). Por vencer: vence hoy o mañana. Fuera de plazo: ya venció, hay que
     * emitir un comprobante de reemplazo.
     */
    public record PlazoEnvioDTO(int porVencer, int fueraDePlazo, List<String> numerosPorVencer, List<String> numerosFueraDePlazo,
                                int porEmitir, List<Long> ventasPorEmitir, String envioDetenido,
                                String sunatSinRespuesta) {}

    @Transactional(readOnly = true)
    public PlazoEnvioDTO plazoDeEnvio() {
        java.time.LocalDate hoy = java.time.LocalDate.now();
        List<String> porVencer = new java.util.ArrayList<>();
        List<String> fuera = new java.util.ArrayList<>();
        comprobanteRepository.findByReemplazadoFalseAndEstadoSunatIn(
                        List.of(Comprobante.EstadoSunat.PENDIENTE, Comprobante.EstadoSunat.RECHAZADO)).stream()
                .filter(Comprobante::faltaQueSunatLoRegistre)
                .filter(c -> c.getVenta() == null || c.getVenta().getEstado() != Venta.EstadoVenta.ANULADA)
                .sorted(java.util.Comparator.comparing(Comprobante::getFechaEmision).thenComparing(Comprobante::getId))
                .forEach(c -> {
                    String numero = c.getSerie() + "-" + Integer.parseInt(c.getNumero());
                    if (c.fueraDePlazo(hoy)) fuera.add(numero);
                    else if (!hoy.isBefore(c.fechaLimiteEnvio().minusDays(1))) porVencer.add(numero);
                });
        // Ventas sin comprobante porque falta un dato de JD: no corre plazo, pero el cliente espera su comprobante
        List<Long> porEmitir = comprobanteRepository.ventasPorEmitir().stream()
                .filter(v -> ose.motivoParaNoEmitir(v) != null).map(Venta::getId).toList();
        // Usuario o clave SOL rechazados (D-9): no sale nada a SUNAT hasta corregirlos y reiniciar
        return new PlazoEnvioDTO(porVencer.size(), fuera.size(), porVencer, fuera, porEmitir.size(), porEmitir,
                envioSunat.motivoEnvioDetenido(),
                // Circuit Breaker abierto (ADS S11): SUNAT no responde, los envíos esperan sin gastar intentos
                ose.avisoNoDisponible());
    }

    /** Archivo guardado del envío a SUNAT: XML firmado o CDR (constancia de recepción, ZIP). */
    public record ArchivoSunat(String nombre, byte[] contenido, boolean esZip) {}

    @Transactional(readOnly = true)
    public ArchivoSunat archivoSunat(boolean esNota, Long id, boolean cdr) {
        String numero;
        com.bomerp.facturacion.comprobante.entity.EnvioSunat envio;
        if (esNota) {
            NotaCredito n = notaCreditoRepository.findById(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Nota de crédito no encontrada: " + id));
            numero = n.getSerie() + "-" + Integer.parseInt(n.getNumero());
            envio = n.getEnvio();
        } else {
            Comprobante c = comprobanteRepository.findById(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comprobante no encontrado: " + id));
            numero = c.getSerie() + "-" + Integer.parseInt(c.getNumero());
            envio = c.getEnvio();
        }
        byte[] contenido = cdr ? envio.getCdr() : envio.getXmlFirmado();
        if (contenido == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, cdr
                    ? numero + " todavía no tiene constancia de SUNAT (CDR)."
                    : numero + " todavía no tiene XML firmado (no se ha enviado a SUNAT).");
        }
        return new ArchivoSunat(cdr ? "CDR_" + numero + ".zip" : numero + ".xml", contenido, cdr);
    }

    /** Una respuesta de SUNAT del historial de envíos (sin el XML ni el CDR: esos se descargan aparte). */
    public record EnvioSunatDTO(Long id, int intento, java.time.LocalDateTime fecha, String resultado, Integer codigo,
                                String mensaje, boolean tieneXml, boolean tieneCdr) {
        static EnvioSunatDTO de(EnvioSunatRegistro r) {
            return new EnvioSunatDTO(r.getId(), r.getIntento(), r.getFecha(), r.getResultado(), r.getCodigo(),
                    r.getMensaje(), r.tieneXml(), r.tieneCdr());
        }
    }

    /** Historial de envíos a SUNAT de un comprobante o de una nota de crédito, el más reciente primero. */
    @Transactional(readOnly = true)
    public List<EnvioSunatDTO> historialEnvios(boolean esNota, Long id) {
        if (esNota ? !notaCreditoRepository.existsById(id) : !comprobanteRepository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, (esNota ? "Nota de crédito" : "Comprobante") + " no encontrado: " + id);
        }
        var registros = esNota ? registrosEnvio.findByNotaCreditoIdOrderByIdDesc(id) : registrosEnvio.findByComprobanteIdOrderByIdDesc(id);
        return registros.stream().map(EnvioSunatDTO::de).toList();
    }

    /** XML o CDR de un envío del historial (p. ej. la constancia de un rechazo que después se reenvió). */
    @Transactional(readOnly = true)
    public ArchivoSunat archivoDeEnvio(Long envioId, boolean cdr) {
        EnvioSunatRegistro r = registrosEnvio.findById(envioId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Envío a SUNAT no encontrado: " + envioId));
        String numero;
        if (r.getComprobanteId() != null) {
            Comprobante c = comprobanteRepository.findById(r.getComprobanteId()).orElseThrow();
            numero = c.getSerie() + "-" + Integer.parseInt(c.getNumero());
        } else {
            NotaCredito n = notaCreditoRepository.findById(r.getNotaCreditoId()).orElseThrow();
            numero = n.getSerie() + "-" + Integer.parseInt(n.getNumero());
        }
        byte[] contenido = cdr ? r.getCdr() : r.getXml();
        if (contenido == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, numero + ": el intento " + r.getIntento()
                    + (cdr ? " no tiene constancia de SUNAT (CDR)." : " no tiene XML firmado."));
        }
        String sufijo = "_intento" + r.getIntento();
        return new ArchivoSunat(cdr ? "CDR_" + numero + sufijo + ".zip" : numero + sufijo + ".xml", contenido, cdr);
    }

    @Transactional(readOnly = true)
    public List<NotaCreditoResponseDTO> listarNotasCredito() {
        return notaCreditoRepository.findAllByOrderByIdDesc().stream().map(NotaCreditoResponseDTO::desdeEntidad).toList();
    }

    @Override
    @Transactional(readOnly=true)
    public boolean devolucionTotalAcreditada(Long ventaId) {
        var original=comprobanteRepository.findByVentaIdAndReemplazadoFalse(ventaId).orElse(null);
        if(original==null || !original.getEstadoSunat().valido()) return false;
        var notas=notaCreditoRepository.findAllByComprobanteReferencia_IdOrderByIdAsc(original.getId());
        if(notas.isEmpty() || notas.stream().anyMatch(n -> !n.parcial() || !n.getEstadoSunat().valido())) return false;
        var suma=notas.stream().map(NotaCredito::getTotal).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        if(suma.compareTo(original.getTotal())!=0) return false;
        var devueltas=cantidadesDevueltas(notas);
        return original.getVenta().getDetalles().stream().allMatch(d -> devueltas.getOrDefault(d.getId(),0).equals(d.getCantidad()));
    }

    @Override @Transactional(readOnly=true)
    public java.util.Map<Long,ComprobantesDeVenta.DevolucionLinea> devolucionesDeVentas(List<Long> ventaIds) {
        var resultado=new java.util.HashMap<Long,ComprobantesDeVenta.DevolucionLinea>();
        if(ventaIds.isEmpty()) return resultado;
        for(int inicio=0;inicio<ventaIds.size();inicio+=500) {
            var ids=comprobanteRepository.findByVenta_IdInOrderByIdAsc(ventaIds.subList(inicio,Math.min(inicio+500,ventaIds.size())))
                    .stream().map(Comprobante::getId).toList();
            if(ids.isEmpty()) continue;
            for(var n:notaCreditoRepository.conLineasDeComprobantes(ids)) for(var l:n.getLineas()) {
                resultado.merge(l.getDetalleVentaId(),new ComprobantesDeVenta.DevolucionLinea(l.getCantidad(),l.getBase(),l.isReingresarStock()?l.getCantidad():0),
                    (a,b)->new ComprobantesDeVenta.DevolucionLinea(a.cantidad()+b.cantidad(),a.base().add(b.base()),a.cantidadReingresada()+b.cantidadReingresada()));
            }
        }
        return resultado;
    }

    public record Reingreso(java.time.LocalDate fecha, String documento, String cliente, int cantidad, java.math.BigDecimal precio, String moneda) {}
    @Transactional(readOnly = true)
    public List<Reingreso> reingresosDeProducto(Long productoId) {
        return notaCreditoRepository.conReingresoDeProducto(productoId).stream().flatMap(n -> {
            var venta=n.getComprobanteReferencia().getVenta();
            var ids=venta.getDetalles().stream().filter(d -> d.getProducto().getId().equals(productoId)).map(d -> d.getId()).toList();
            return n.getLineas().stream().filter(l -> l.isReingresarStock() && ids.contains(l.getDetalleVentaId()))
                    .map(l -> new Reingreso(n.getFechaEmision(),"Nota de crédito "+n.getSerie()+"-"+n.getNumero(),
                            venta.getCliente().getNombreORazonSocial(),l.getCantidad(),l.getBase().divide(java.math.BigDecimal.valueOf(l.getCantidad()),2,java.math.RoundingMode.HALF_UP),venta.getMoneda().name()));
        }).toList();
    }
    public record LineaDisponible(Long detalleVentaId, String descripcion, int vendida, int disponible,
                                   java.math.BigDecimal precioBase, boolean permiteStock) {}
    public record OpcionesNota(Long comprobanteId, String numero, String moneda, List<LineaDisponible> lineas) {}

    @Transactional(readOnly = true)
    public OpcionesNota opcionesNotaParcial(Long id) {
        var c = comprobanteRepository.findById(id).orElseThrow(() -> new com.bomerp.config.RecursoNoEncontradoException("Comprobante no encontrado"));
        exigirNotaParcial(c);
        var previas = notaCreditoRepository.findAllByComprobanteReferencia_IdOrderByIdAsc(id);
        var cantidades = cantidadesDevueltas(previas);
        return new OpcionesNota(id, c.getSerie()+"-"+c.getNumero(), c.getVenta().getMoneda().name(),
                c.getVenta().getDetalles().stream().map(d -> new LineaDisponible(d.getId(), d.getDescripcion(), d.getCantidad(),
                        d.getCantidad()-cantidades.getOrDefault(d.getId(),0),
                        d.calcularSubtotalDetalle().divide(java.math.BigDecimal.valueOf(d.getCantidad()),10,java.math.RoundingMode.HALF_UP),
                        !d.getProducto().esServicio())).toList());
    }

    @Transactional
    public NotaCreditoResponseDTO emitirNotaParcial(Long id,
            com.bomerp.facturacion.notacredito.dto.NotaCreditoParcialRequest request, String usuario) {
        var c = comprobanteRepository.findById(id).orElseThrow(() -> new com.bomerp.config.RecursoNoEncontradoException("Comprobante no encontrado"));
        // El mismo orden y bloqueo de fila que Cobranza y anulación de ventas.
        ventaService.obtenerParaCobro(c.getVenta().getId());
        entityManager.refresh(c.getVenta(), jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        c = comprobanteRepository.bloquear(id).orElseThrow();
        var repetida = notaCreditoRepository.findBySolicitudId(request.solicitudId().toString());
        if (repetida.isPresent()) {
            var n = repetida.get();
            boolean iguales = n.getComprobanteReferencia().getId().equals(id) && n.getMotivo().equals(request.motivo().trim())
                    && n.getLineas().size()==request.lineas().size() && request.lineas().stream().allMatch(l ->
                    n.getLineas().stream().anyMatch(x -> x.getDetalleVentaId().equals(l.detalleVentaId())
                            && x.getCantidad()==l.cantidad() && x.isReingresarStock()==l.reingresarStock()));
            if (!iguales) throw new com.bomerp.config.ReglaNegocioException("Esta solicitud ya se utilizó con otros datos.");
            return NotaCreditoResponseDTO.desdeEntidad(n);
        }
        exigirNotaParcial(c);
        var previas = notaCreditoRepository.findAllByComprobanteReferencia_IdOrderByIdAsc(id);
        if (previas.stream().anyMatch(n -> !n.parcial())) throw new com.bomerp.config.ReglaNegocioException("El comprobante ya tiene una nota de anulación total.");
        var cantidades = cantidadesDevueltas(previas);
        var vistas = new java.util.HashSet<Long>();
        var stock = new java.util.HashMap<Long,Integer>();
        var nota = new NotaCredito(); nota.setComprobanteReferencia(c); nota.setCodigoMotivo("07");
        nota.setMotivo(request.motivo().trim()); nota.setSolicitudId(request.solicitudId().toString()); nota.setRegistradoPor(usuario);
        for (var l : request.lineas()) {
            if (!vistas.add(l.detalleVentaId())) throw new IllegalArgumentException("No repita una línea en la devolución.");
            var d = c.getVenta().getDetalles().stream().filter(x -> x.getId().equals(l.detalleVentaId())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("La línea no pertenece al comprobante."));
            int anteriores = cantidades.getOrDefault(d.getId(),0);
            if (l.cantidad()<=0 || l.cantidad()>d.getCantidad()-anteriores)
                throw new com.bomerp.config.ReglaNegocioException("La cantidad supera lo disponible de: "+d.getDescripcion());
            boolean servicio = d.getProducto().esServicio();
            if (servicio && l.reingresarStock()) throw new IllegalArgumentException("Los servicios no ingresan al stock.");
            var linea = new com.bomerp.facturacion.notacredito.entity.LineaNotaCredito();
            linea.setDetalleVentaId(d.getId()); linea.setDescripcion(d.getDescripcion()); linea.setCantidad(l.cantidad());
            linea.setUnidadMedida(servicio ? "ZZ" : "NIU"); linea.setReingresarStock(l.reingresarStock());
            // Reparto acumulado de la base redondeada: nunca devuelve más céntimos que la línea original.
            var divisor = java.math.BigDecimal.valueOf(d.getCantidad());
            var acumulada = d.calcularSubtotalDetalle().multiply(java.math.BigDecimal.valueOf(anteriores+l.cantidad())).divide(divisor,2,java.math.RoundingMode.HALF_UP);
            var previa = d.calcularSubtotalDetalle().multiply(java.math.BigDecimal.valueOf(anteriores)).divide(divisor,2,java.math.RoundingMode.HALF_UP);
            linea.setBase(acumulada.subtract(previa)); nota.getLineas().add(linea);
            if (l.reingresarStock()) stock.merge(d.getProducto().getId(),l.cantidad(),Integer::sum);
        }
        if (nota.getLineas().isEmpty()) throw new IllegalArgumentException("Seleccione al menos una línea.");
        var baseAnterior = previas.stream().map(NotaCredito::calcularBase).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        var igvAnterior = previas.stream().map(NotaCredito::calcularIgv).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        var igv = Venta.calcularIgv(baseAnterior.add(nota.calcularBase())).subtract(igvAnterior);
        nota.setTotal(nota.calcularBase().add(igv));
        if (nota.getTotal().signum()<=0) throw new IllegalArgumentException("La nota debe tener un importe positivo.");
        nota.setSerie(c.getTipo()==Comprobante.TipoComprobante.FACTURA ? serieNotaFactura : serieNotaBoleta);
        nota.setNumero(correlativoService.siguiente(nota.getSerie()));
        notaCreditoRepository.saveAndFlush(nota);
        ventaService.registrarDevolucionParcial(c.getVenta().getId(),nota.getTotal(),stock);
        envioSunat.programarNota(nota.getId());
        return NotaCreditoResponseDTO.desdeEntidad(nota);
    }

    private static java.util.Map<Long,Integer> cantidadesDevueltas(List<NotaCredito> notas) {
        var cantidades = new java.util.HashMap<Long,Integer>();
        // Las notas rechazadas también reservan cantidades: la devolución comercial ya ocurrió.
        notas.stream().flatMap(n -> n.getLineas().stream()).forEach(l -> cantidades.merge(l.getDetalleVentaId(),l.getCantidad(),Integer::sum));
        return cantidades;
    }

    private static void exigirNotaParcial(Comprobante c) {
        if (c.esImportado() || c.isReemplazado() || !c.getEstadoSunat().valido() || c.getVenta().getEstado()!=Venta.EstadoVenta.REGISTRADA)
            throw new com.bomerp.config.ReglaNegocioException("Solo se devuelve sobre un comprobante vigente aceptado u observado de una venta registrada.");
    }

    /** Emisión manual desde la API: responde con el DTO (la entidad lleva la venta completa). */
    @Transactional
    public ComprobanteResponseDTO emitir(Long ventaId) {
        return ComprobanteResponseDTO.desdeEntidad(emitirComprobanteParaVenta(ventaId));
    }

    /**
     * Tras la aceptación de SUNAT: deja el envío automático del comprobante por correo (PDF + XML firmado), si
     * corresponde. Lo entrega en segundo plano EntregaComprobanteService, que registra cada intento en Oracle.
     */
    public void enviarFacturaCorreoSiTieneCorreo(Long comprobanteId) {
        entrega.solicitarAutomatico(comprobanteId);
    }

    /** Ver EntregaComprobanteService.motivoParaNoEnviar: decide el ambiente registrado en el comprobante. */
    static String motivoParaNoEnviarAlCliente(Comprobante c) {
        return com.bomerp.facturacion.correo.service.EntregaComprobanteService.motivoParaNoEnviar(c);
    }

    /** Reenvío manual por correo al cliente (ver EntregaComprobanteService.solicitarReenvio). */
    public com.bomerp.facturacion.correo.dto.EntregaCorreoDTO enviarFacturaCorreo(Long comprobanteId, boolean confirmar, String usuario) {
        return entrega.solicitarReenvio(comprobanteId, confirmar, usuario);
    }

    public com.bomerp.facturacion.correo.dto.EntregaCorreoDTO entregaPorCorreo(Long comprobanteId) {
        return entrega.entrega(comprobanteId);
    }
}
