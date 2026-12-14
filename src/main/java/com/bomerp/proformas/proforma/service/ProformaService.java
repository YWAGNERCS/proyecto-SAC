package com.bomerp.proformas.proforma.service;
import com.bomerp.config.ReglaNegocioException;
import com.bomerp.config.empresa.ConfiguracionEmpresaService;
import com.bomerp.config.empresa.EmpresaProperties;
import com.bomerp.seguridad.descuento.TopeDescuentoService;
import com.bomerp.config.tipocambio.TipoCambioService;
import com.bomerp.proformas.proformarequest.entity.ProformaRequest;
import com.bomerp.proformas.pdf.service.GeneradorPdfService;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.proformas.proforma.dto.ProformaResponseDTO;
import com.bomerp.proformas.proforma.repository.ProformaRepository;
import com.bomerp.proformas.proforma.entity.Proforma;
import com.bomerp.proformas.itemproforma.entity.ItemProforma;

import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.catalogo.producto.service.ProductoService;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.clientes.cliente.service.ClienteService;
import com.bomerp.config.RecursoNoEncontradoException;
import com.bomerp.notificaciones.notificacion.service.NotificadorCorreo;
import com.bomerp.notificaciones.notificacion.service.NotificadorWhatsApp;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bomerp.config.paginacion.Orden;
import com.bomerp.config.paginacion.Pagina;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@Transactional
public class ProformaService {
    private final com.bomerp.tributacion.TasasDetraccionService tasasDetraccion;

    private final ProformaRepository proformaRepository;
    private final ClienteService clienteService;
    private final ProductoService productoService;
    private final NotificadorWhatsApp notificadorWhatsApp;
    private final NotificadorCorreo notificadorCorreo;
    private final GeneradorPdfService generadorPdfService;
    private final TipoCambioService tipoCambioService;
    private final TopeDescuentoService topeDescuentoService;
    private final com.bomerp.seguridad.acceso.AccesoUsuario acceso;
    private final EmpresaProperties empresa;
    private final ConfiguracionEmpresaService configuracionEmpresaService;
    /** Transacciones cortas de enviar(): el correo sale entre ambas, sin conexión a la base tomada. */
    private final org.springframework.transaction.support.TransactionTemplate soloLectura;
    private final org.springframework.transaction.support.TransactionTemplate escritura;

    @Autowired
    public ProformaService(ProformaRepository proformaRepository,
                              ClienteService clienteService,
                              ProductoService productoService,
                              NotificadorWhatsApp notificadorWhatsApp,
                              NotificadorCorreo notificadorCorreo,
                              GeneradorPdfService generadorPdfService,
                              TipoCambioService tipoCambioService,
                              TopeDescuentoService topeDescuentoService,
                              com.bomerp.seguridad.acceso.AccesoUsuario acceso,
                              org.springframework.transaction.PlatformTransactionManager txManager,
                              EmpresaProperties empresa,
                              ConfiguracionEmpresaService configuracionEmpresaService,
                              com.bomerp.tributacion.TasasDetraccionService tasasDetraccion) {
        this.soloLectura = new org.springframework.transaction.support.TransactionTemplate(txManager);
        this.soloLectura.setReadOnly(true);
        this.escritura = new org.springframework.transaction.support.TransactionTemplate(txManager);
        this.proformaRepository = proformaRepository;
        this.clienteService = clienteService;
        this.productoService = productoService;
        this.notificadorWhatsApp = notificadorWhatsApp;
        this.notificadorCorreo = notificadorCorreo;
        this.generadorPdfService = generadorPdfService;
        this.tipoCambioService = tipoCambioService;
        this.topeDescuentoService = topeDescuentoService;
        this.acceso = acceso;
        this.empresa = empresa;
        this.configuracionEmpresaService = configuracionEmpresaService;
        this.tasasDetraccion = tasasDetraccion;
    }

    public ProformaService(ProformaRepository proformaRepository,
                              ClienteService clienteService,
                              ProductoService productoService,
                              NotificadorWhatsApp notificadorWhatsApp,
                              NotificadorCorreo notificadorCorreo,
                              GeneradorPdfService generadorPdfService,
                              TipoCambioService tipoCambioService,
                              TopeDescuentoService topeDescuentoService,
                              com.bomerp.seguridad.acceso.AccesoUsuario acceso,
                              org.springframework.transaction.PlatformTransactionManager txManager,
                              EmpresaProperties empresa) {
        this(proformaRepository, clienteService, productoService, notificadorWhatsApp, notificadorCorreo,
                generadorPdfService, tipoCambioService, topeDescuentoService, acceso, txManager, empresa, null, null);
    }

    /** Lista para el controller: el DTO lee los ítems (LAZY), así que se arma dentro de la transacción. */
    @Transactional(readOnly = true)
    public List<ProformaResponseDTO> listar(Proforma.EstadoProforma estado, Long clienteId) {
        List<Proforma> proformas = estado != null ? proformaRepository.findByEstado(estado) : proformaRepository.findAll();
        return proformas.stream()
                .filter(p -> clienteId == null || p.getCliente().getId().equals(clienteId))
                .sorted(java.util.Comparator.comparing(Proforma::getId).reversed())
                .map(ProformaResponseDTO::desdeEntidad)
                .toList();
    }

    /** Orden de siempre: la más nueva primero. */
    private static final Comparator<Proforma> RECIENTES_PRIMERO = Comparator.comparing(Proforma::getId).reversed();

    /** Columnas que la pantalla de Proformas puede ordenar; el total se compara en soles (ver Orden.enSoles). */
    private static Map<String, Orden.Campo<Proforma>> camposOrden(java.math.BigDecimal tipoCambioHoy) {
        return Map.of(
                "id", Orden.valor(Proforma::getId),
                "cliente", Orden.texto((Proforma p) -> p.getCliente().getNombreORazonSocial()),
                "fecha", Orden.valor(Proforma::getFechaEmision),
                "estado", Orden.texto((Proforma p) -> p.getEstado().name()),
                "total", Orden.valor((Proforma p) -> Orden.enSoles(p.calcularTotal(),
                        p.getMoneda() == Proforma.Moneda.DOLARES, p.getTipoCambio(), tipoCambioHoy)));
    }

    /**
     * Proformas por páginas (pantalla de Proformas). Sin orden pedido pagina la base de datos; con un
     * orden (p. ej. "total,desc", que no es una columna) se ordena todo el filtro y luego se pagina.
     */
    @Transactional(readOnly = true)
    public Pagina<ProformaResponseDTO> listarPagina(Proforma.EstadoProforma estado, Long clienteId,
                                                    Integer pagina, Integer tamano, String orden) {
        if (orden == null || orden.isBlank()) {
            return Pagina.de(proformaRepository.buscarPagina(estado, clienteId, Pagina.pedido(pagina, tamano)),
                    ProformaResponseDTO::desdeEntidad);
        }
        java.math.BigDecimal tipoCambioHoy = Orden.pide(orden, "total") ? tipoCambioService.resolverSiSePuede(null) : null;
        List<Proforma> ordenadas = Orden.ordenar(proformaRepository.buscar(estado, clienteId), orden,
                camposOrden(tipoCambioHoy), RECIENTES_PRIMERO);
        return Pagina.deLista(ordenadas, Pagina.pedido(pagina, tamano), ProformaResponseDTO::desdeEntidad);
    }

    /** Fachada para Reportes: proformas PENDIENTES (entidades, con su cliente e ítems). */
    @Transactional(readOnly = true)
    public List<Proforma> pendientes() {
        return proformaRepository.findByEstado(Proforma.EstadoProforma.PENDIENTE);
    }

    /**
     * Crea una proforma a partir del DTO recibido del formulario.
     * El precio de cada item se "congela" con el precio vigente del
     * producto en este momento (ver ItemProforma).
     */
    public ProformaResponseDTO crear(ProformaRequest.CrearProformaDTO request) {
        Cliente cliente = clienteService.obtenerPorId(request.clienteId());

        Proforma proforma = new Proforma();
        proforma.setCliente(cliente);
        proforma.setMoneda(request.moneda());
        proforma.setFechaEmision(LocalDate.now());
        String condiciones = request.condicionesPago();
        if (condiciones != null && condiciones.length() > 1000) {
            throw new IllegalArgumentException("Las condiciones de pago admiten hasta 1000 caracteres.");
        }
        proforma.setCondicionesPago(condiciones == null || condiciones.isBlank() ? null : condiciones.strip());
        if(request.cotizacion()!=null)proforma.setCotizacion(request.cotizacion().aEntidad());
        if(proforma.getCotizacion()!=null && proforma.getCotizacion().getClasificacionDetraccion()!=null) {
            var clase=proforma.getCotizacion().getClasificacionDetraccion();
            proforma.getCotizacion().setPorcentajeDetraccion(tasasDetraccion!=null?tasasDetraccion.porcentaje(clase):clase.porcentaje());
        }

        int dias = request.diasVigencia() != null ? request.diasVigencia() : 15; // 15 días por defecto
        proforma.setFechaVencimiento(LocalDate.now().plusDays(dias));

        // Los productos pueden estar en otra moneda: su precio se convierte a la moneda de la
        // proforma con el tipo de cambio, que queda guardado (y se respeta al convertirla en venta).
        List<Producto> productos = request.items().stream()
                .map(i -> productoService.obtenerPorId(i.productoId())).toList();
        List<java.math.BigDecimal> descuentos = request.items().stream()
                .map(i -> topeDescuentoService.validar(i.descuentoPorcentaje())).toList();
        String moneda = request.moneda().name();
        boolean requiereConversion = productos.stream().anyMatch(p -> !p.getMoneda().name().equals(moneda));
        java.math.BigDecimal tc = requiereConversion
                ? tipoCambioService.resolver(request.tipoCambio())
                : tipoCambioService.resolverSiSePuede(request.tipoCambio());
        proforma.setTipoCambio(tc);

        String simbolo = "DOLARES".equals(moneda) ? "US$" : "S/";
        for (int i = 0; i < productos.size(); i++) {
            Producto producto = productos.get(i);
            ProformaRequest.ItemDTO pedido = request.items().get(i);
            java.math.BigDecimal catalogo = TipoCambioService.convertir(producto.calcularPrecioVenta(),
                    producto.getMoneda().name(), moneda, tc);
            // Precio editado al cotizar (auditoría M1): solo sube, con motivo y permiso; el catálogo no cambia
            com.bomerp.config.PrecioDeLinea precio = com.bomerp.config.PrecioDeLinea.resolver(catalogo,
                    pedido.precioUnitario(), pedido.motivoPrecio(), producto.getNombre(), simbolo,
                    pedido.precioUnitario() != null && acceso.puedeEditarPrecios(), acceso.usuarioActual());
            ItemProforma item = new ItemProforma(producto, pedido.cantidad(), precio.precioUnitario(), descuentos.get(i));
            item.aplicarPrecio(precio);
            item.setNombreCotizado(producto.getNombre());
            item.setAmbiente(pedido.ambiente()==null||pedido.ambiente().isBlank()?null:pedido.ambiente().strip());
            item.setUnidadMedida(pedido.unidadMedida()==null||pedido.unidadMedida().isBlank()?null:pedido.unidadMedida().strip());
            item.setDescripcionAmpliada(pedido.descripcionAmpliada()==null?producto.getDescripcion():pedido.descripcionAmpliada().strip());
            if (precio.editado()) {
                com.bomerp.seguridad.acceso.DetalleHistorial.anotar("Editó el precio de "
                        + precio.paraHistorial(producto.getNombre(), simbolo));
            }
            proforma.agregarItem(item);
        }

        return ProformaResponseDTO.desdeEntidad(proformaRepository.save(proforma));
    }

    /**
     * Resultado de enviar una proforma, para mostrarlo en pantalla.
     * whatsapp: SIMULADO | SIN_TELEFONO | NO_SOLICITADO · correo: ENVIADO | FALLO | SIN_CORREO | NO_SOLICITADO
     */
    public record ResultadoEnvio(String whatsapp, String correo, String mensaje) {}

    private static final String ASUNTO_CORREO = "Cotización JD Refrigeración S.A.C.";

    /** Lo que se arma en la transacción corta de lectura para enviar luego sin tener la base ocupada. */
    private record EnvioPreparado(String resumen, String telefono, String correo, String html, byte[] pdf) {}

    /**
     * RF confirmado: Lisandro envía proformas solo por WhatsApp y correo.
     * <p>
     * Va en tres pasos para no tener una conexión a la base abierta mientras se habla con el servidor de
     * correo (que puede tardar segundos): (1) transacción corta que valida y arma el HTML y el PDF en memoria;
     * (2) el envío, fuera de toda transacción; (3) transacción corta que marca lo que sí salió.
     * Un fallo del PDF y un fallo del correo se tratan por separado: si falla el PDF se manda el correo sin
     * adjunto (ENVIADO_SIN_PDF); si falla el correo NO se reintenta por otra vía, para no duplicar envíos.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public ResultadoEnvio enviar(Long proformaId, boolean porWhatsApp, boolean porCorreo) {
        EnvioPreparado envio = soloLectura.execute(estado -> preparar(proformaId, porCorreo));

        String estadoWhatsApp = "NO_SOLICITADO";
        if (porWhatsApp) {
            if (envio.telefono() == null || envio.telefono().isBlank()) {
                estadoWhatsApp = "SIN_TELEFONO";
            } else {
                // Aún simulado: solo queda en el registro (ver auditoría B1)
                notificadorWhatsApp.enviarWhatsApp(envio.telefono(), envio.resumen());
                estadoWhatsApp = "SIMULADO";
            }
        }

        String estadoCorreo = "NO_SOLICITADO";
        if (porCorreo) {
            if (envio.correo() == null || envio.correo().isBlank()) {
                estadoCorreo = "SIN_CORREO";
            } else if (envio.pdf() != null) {
                try {
                    notificadorCorreo.enviarConAdjuntos(new NotificadorCorreo.MensajeCorreo(envio.correo(),
                            ASUNTO_CORREO, envio.html(), List.of(new NotificadorCorreo.Adjunto(
                                    "Cotizacion_" + proformaId + ".pdf", envio.pdf(), "application/pdf")), null));
                    estadoCorreo = "ENVIADO";
                } catch (NotificadorCorreo.CorreoNoEnviadoException e) {
                    log.warn("Cotización #{}: el correo a {} no salió: {}", proformaId,
                            NotificadorCorreo.ocultar(envio.correo()), e.getMessage());
                    estadoCorreo = "FALLO";
                }
            } else {
                // Solo cuando falló el PDF (ya quedó en el log): el cliente recibe al menos el detalle en el correo
                estadoCorreo = notificadorCorreo.enviarCorreo(envio.correo(), ASUNTO_CORREO, envio.html())
                        ? "ENVIADO_SIN_PDF" : "FALLO";
            }
        }

        boolean marcarCorreo = estadoCorreo.startsWith("ENVIADO");
        if (porCorreo) {
            String ultimoEstado = estadoCorreo;
            escritura.executeWithoutResult(estado -> {
                Proforma proforma = obtenerOFallar(proformaId);
                if(marcarCorreo) proforma.setEnviadoCorreo(true);
                proforma.setUltimoEstadoCorreo(ultimoEstado);
                proforma.setUltimoIntentoCorreo(java.time.LocalDateTime.now(java.time.ZoneId.of("America/Lima")));
                proforma.setUltimoDestinatarioCorreo(envio.correo());
                proformaRepository.save(proforma);
            });
        }
        return new ResultadoEnvio(estadoWhatsApp, estadoCorreo,
                mensajeEnvio(proformaId, estadoWhatsApp, estadoCorreo, envio.telefono(), envio.correo()));
    }

    /** Paso 1 de enviar(): valida el estado y arma todo lo que lee entidades LAZY (cliente, ítems). */
    private EnvioPreparado preparar(Long proformaId, boolean porCorreo) {
        Proforma proforma = obtenerOFallar(proformaId);
        if (proforma.getEstado() != Proforma.EstadoProforma.PENDIENTE
                && proforma.getEstado() != Proforma.EstadoProforma.ACEPTADA) {
            throw new ReglaNegocioException("No se puede enviar la cotización #" + proformaId
                    + ": está " + proforma.getEstado() + ".");
        }
        String resumen = "Cotización #" + proforma.getId() + " por un total de "
                + proforma.calcularTotal() + " " + proforma.getMoneda();
        String correo = proforma.getCliente().getCorreo();
        String html = null;
        byte[] pdf = null;
        if (porCorreo && correo != null && !correo.isBlank()) {
            html = generarHtmlProforma(proforma);
            try {
                pdf = generadorPdfService.generarProformaPdf(proforma);
            } catch (RuntimeException e) {
                log.error("Cotización #{}: no se pudo generar el PDF, se enviará sin adjunto: {}",
                        proformaId, e.getMessage(), e);
            }
        }
        return new EnvioPreparado(resumen, proforma.getCliente().getTelefono(), correo, html, pdf);
    }

    /** PDF de la proforma para verlo antes de enviarlo (el mismo que se adjunta al correo). */
    public record PdfProforma(String nombreArchivo, byte[] contenido) {}

    @Transactional(readOnly = true)
    public PdfProforma pdf(Long proformaId) {
        Proforma proforma = obtenerOFallar(proformaId);
        return new PdfProforma("Cotizacion_" + proformaId + ".pdf", generadorPdfService.generarProformaPdf(proforma));
    }

    private static String mensajeEnvio(Long id, String whatsapp, String correo, String telefono, String email) {
        String w = switch (whatsapp) {
            case "SIMULADO" -> "envío por WhatsApp a " + telefono + " simulado, sin entrega al cliente";
            case "SIN_TELEFONO" -> "WhatsApp no enviado: el cliente no tiene teléfono";
            default -> null;
        };
        String c = switch (correo) {
            case "ENVIADO" -> "correo enviado a " + email;
            case "ENVIADO_SIN_PDF" -> "correo enviado a " + email + " SIN el PDF adjunto (no se pudo generar; revise el registro)";
            case "FALLO" -> "el correo a " + email + " NO se pudo enviar (revise la configuración de correo)";
            case "SIN_CORREO" -> "correo no enviado: el cliente no tiene correo";
            default -> null;
        };
        return "Cotización #" + id + ": " + java.util.stream.Stream.of(w, c)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.joining("; ")) + ".";
    }

    String generarHtmlProforma(Proforma proforma) {
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html><body style='font-family: Arial, sans-serif; background-color: #1b1b1b; color: #ffffff; padding: 20px; margin: 0;'>");
        sb.append("<div style='max-width: 600px; margin: 0 auto; background-color: #242424; border-radius: 8px; padding: 30px; box-shadow: 0 4px 8px rgba(0,0,0,0.2);'>");
        sb.append("<div style='text-align: left; margin-bottom: 20px;'><img src='cid:logo' alt='JD Refrigeración' style='max-height: 80px;' /></div>");
        sb.append("<h2 style='color: #ffffff; margin-bottom: 10px;'>Gracias por cotizar con nosotros el ").append(proforma.getFechaEmision()).append("</h2>");
        sb.append("<p style='color: #cccccc; margin-bottom: 30px;'>A continuación, se detallan los productos y servicios solicitados para su proyecto.</p>");
        
        sb.append("<p style='color: #aaaaaa; font-size: 14px; margin: 5px 0;'>Número de cotización: ").append(proforma.getId()).append("</p>");
        sb.append("<p style='color: #aaaaaa; font-size: 14px; margin: 5px 0;'>Válido hasta: ").append(proforma.getFechaVencimiento()).append("</p>");
        if(proforma.getCotizacion()!=null) {
            agregarDatoHtml(sb,"Atención",proforma.getCotizacion().getAtencion());
            agregarDatoHtml(sb,"Referencia / proyecto",proforma.getCotizacion().getReferencia());
        }
        
        sb.append("<h3 style='color: #ffffff; margin-top: 30px; border-bottom: 1px solid #444; padding-bottom: 10px;'>Detalles de la cotización</h3>");
        
        sb.append("<table style='width: 100%; border-collapse: collapse; margin-top: 15px;'>");
        sb.append("<tr style='border-bottom: 1px solid #444;'>");
        sb.append("<th style='text-align: left; padding: 10px 0; color: #aaaaaa; font-size: 12px;'>Descripción del elemento</th>");
        sb.append("<th style='text-align: center; padding: 10px 0; color: #aaaaaa; font-size: 12px;'>Cantidad</th>");
        sb.append("<th style='text-align: right; padding: 10px 0; color: #aaaaaa; font-size: 12px;'>Precio</th>");
        sb.append("</tr>");
        
        for (ItemProforma item : proforma.getItems()) {
            sb.append("<tr style='border-bottom: 1px solid #333;'>");
            sb.append("<td style='padding: 15px 0;'>")
              .append("<strong style='display: block; color: #ffffff;'>").append(org.springframework.web.util.HtmlUtils.htmlEscape(item.nombreParaCotizacion())).append("</strong>")
              .append("<span style='font-size: 12px; color: #888888; white-space: pre-wrap;'>").append(org.springframework.web.util.HtmlUtils.htmlEscape(item.descripcionParaCotizacion() == null ? "" : item.descripcionParaCotizacion())).append("</span>")
              .append(item.getDescuentoPorcentaje().signum() > 0
                      ? "<span style='display: block; font-size: 12px; color: #7fd18b;'>Descuento "
                        + item.getDescuentoPorcentaje().stripTrailingZeros().toPlainString() + " %</span>"
                      : "")
              .append("</td>");
            sb.append("<td style='padding: 15px 0; text-align: center; color: #ffffff;'>").append(item.getCantidad()).append("</td>");
            sb.append("<td style='padding: 15px 0; text-align: right; color: #ffffff;'>").append(proforma.getMoneda()).append(" ").append(item.calcularSubtotalItem()).append("</td>");
            sb.append("</tr>");
        }
        sb.append("</table>");
        agregarDatoHtml(sb,"Condiciones de pago",proforma.getCondicionesPago());
        if(proforma.getCotizacion()!=null) {
            var datos=proforma.getCotizacion();
            agregarDatoHtml(sb,"Alcance del trabajo",datos.getAlcance());
            agregarDatoHtml(sb,"No incluye / exclusiones",datos.getExclusiones());
            agregarDatoHtml(sb,"Plazo de entrega",datos.getPlazoEntrega());
            agregarDatoHtml(sb,"Plazo de ejecución",datos.getPlazoEjecucion());
            agregarDatoHtml(sb,"Garantía",datos.getGarantia());
        }
        sb.append("<table style='width: 100%; margin-top: 30px; border-top: 1px solid #444; padding-top: 15px;'>");
        sb.append("<tr><td style='color: #aaaaaa; padding: 5px 0;'>Subtotal de la cotización</td><td style='text-align: right; color: #ffffff;'>").append(proforma.getMoneda()).append(" ").append(proforma.calcularSubtotal()).append("</td></tr>");
        sb.append("<tr><td style='color: #aaaaaa; padding: 5px 0;'>IGV (18%)</td><td style='text-align: right; color: #ffffff;'>").append(proforma.getMoneda()).append(" ").append(proforma.calcularIgv()).append("</td></tr>");
        sb.append("<tr><td style='color: #ffffff; font-weight: bold; font-size: 18px; padding: 10px 0;'>Total de la cotización</td><td style='text-align: right; color: #ffffff; font-weight: bold; font-size: 18px;'>").append(proforma.getMoneda()).append(" ").append(proforma.calcularTotal()).append("</td></tr>");
        sb.append("</table>");
        
        String telefonoWhatsApp = whatsappEmpresa();
        String enlaceWhatsApp = construirEnlaceWhatsApp(proforma, telefonoWhatsApp);
        sb.append("<div style='margin-top: 40px; background-color: #2b2b2b; padding: 20px; border-radius: 8px; border: 1px solid #444;'>");
        sb.append("<h4 style='color: #ffffff; margin-top: 0;'>Aprobación</h4>");
        sb.append("<p style='color: #cccccc; font-size: 14px;'>Para aceptar esta cotización, puede responder a este correo");
        if (enlaceWhatsApp != null) sb.append(" o escribirnos por WhatsApp");
        sb.append(", indicando el número de cotización.</p>");
        if (enlaceWhatsApp != null) {
            sb.append("<a href='").append(enlaceWhatsApp).append("' target='_blank' rel='noopener noreferrer' style='display: inline-block; background-color: #25D366; color: #ffffff; text-decoration: none; padding: 12px 22px; border-radius: 6px; font-weight: bold; font-size: 15px; margin-top: 10px;'><img src='cid:whatsapp' alt='' width='20' height='20' style='vertical-align: middle; margin-right: 8px; border: 0;' />Responder por WhatsApp</a>");
            String numero = telefonoWhatsApp.replaceAll("\\D", "");
            if (numero.equals("900000000") || numero.equals("51900000000")) {
                sb.append("<p style='color: #cccccc; font-size: 12px;'>Número de ejemplo para pruebas. No es el WhatsApp oficial de JD.</p>");
            }
        }
        sb.append("</div>");
        
        sb.append("</div></body></html>");
        
        return sb.toString();
    }

    String construirEnlaceWhatsApp(Proforma proforma) {
        return construirEnlaceWhatsApp(proforma, whatsappEmpresa());
    }

    private String whatsappEmpresa() {
        return (configuracionEmpresaService != null)
                ? configuracionEmpresaService.obtener().whatsapp()
                : (empresa != null ? empresa.telefono() : null);
    }

    private String construirEnlaceWhatsApp(Proforma proforma, String tel) {
        if (tel == null || tel.isBlank()) return null;
        String digitos = tel.replaceAll("\\D", "");
        if (digitos.isBlank()) return null;
        String numero = digitos.length() == 9 ? "51" + digitos : digitos;
        String clienteNombre = (proforma.getCliente() != null && proforma.getCliente().getNombreORazonSocial() != null)
                ? proforma.getCliente().getNombreORazonSocial() : "";
        String mensaje = "Hola, quiero aceptar la cotización N.º " + proforma.getId() + "."
                + (clienteNombre.isBlank() ? "" : " Soy " + clienteNombre + ".")
                + " Total: " + proforma.getMoneda() + " " + proforma.calcularTotal() + ".";
        return "https://wa.me/" + numero + "?text="
                + java.net.URLEncoder.encode(mensaje, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static void agregarDatoHtml(StringBuilder html,String etiqueta,String valor) {
        if(valor==null||valor.isBlank())return;
        html.append("<p style='color: #cccccc; white-space: pre-wrap;'><strong>")
                .append(etiqueta).append(":</strong> ").append(org.springframework.web.util.HtmlUtils.htmlEscape(valor)).append("</p>");
    }

    /**
     * Marca la proforma como aceptada. La conversión real a Venta
     * (RF: "convertir cotización aceptada en venta sin doble digitación")
     * se implementa en VentaService, que reutiliza este mismo objeto
     * Proforma como fuente de datos — se conecta cuando se construya
     * el módulo de Ventas.
     */
    public ProformaResponseDTO aceptar(Long proformaId) {
        Proforma proforma = obtenerOFallar(proformaId);
        if (proforma.getEstado() != Proforma.EstadoProforma.PENDIENTE) {
            throw new ReglaNegocioException("Solo se acepta una cotización PENDIENTE. La #" + proformaId
                    + " está " + proforma.getEstado() + ".");
        }
        validarNoVencida(proforma);
        proforma.setEstado(Proforma.EstadoProforma.ACEPTADA);
        return ProformaResponseDTO.desdeEntidad(proformaRepository.save(proforma));
    }

    /** El cliente no la acepta (o se echa atrás antes de convertirla en venta). */
    public ProformaResponseDTO rechazar(Long proformaId) {
        Proforma proforma = obtenerOFallar(proformaId);
        if (proforma.getEstado() != Proforma.EstadoProforma.PENDIENTE
                && proforma.getEstado() != Proforma.EstadoProforma.ACEPTADA) {
            throw new ReglaNegocioException("No se puede rechazar la cotización #" + proformaId
                    + ": está " + proforma.getEstado() + ".");
        }
        proforma.setEstado(Proforma.EstadoProforma.RECHAZADA);
        return ProformaResponseDTO.desdeEntidad(proformaRepository.save(proforma));
    }

    /**
     * Marca como VENCIDA toda proforma PENDIENTE cuya fecha de vencimiento ya pasó.
     * La ejecuta ProformaScheduledService todos los días.
     *
     * @return cuántas proformas se vencieron
     */
    @org.springframework.transaction.annotation.Transactional
    public int marcarVencidas() {
        List<Proforma> vencidas = proformaRepository
                .findByEstadoAndFechaVencimientoBefore(
                        Proforma.EstadoProforma.PENDIENTE, LocalDate.now());
        for (Proforma c : vencidas) {
            c.setEstado(Proforma.EstadoProforma.VENCIDA);
        }
        proformaRepository.saveAll(vencidas);
        return vencidas.size();
    }

    private void validarNoVencida(Proforma proforma) {
        if (proforma.getFechaVencimiento() != null
                && proforma.getFechaVencimiento().isBefore(LocalDate.now())) {
            throw new IllegalStateException(
                    "La cotización #" + proforma.getId() + " ya venció y no puede aceptarse");
        }
    }

    /** Fachada para Ventas: la proforma ya se convirtió en la venta indicada. */
    public void marcarConvertida(Long proformaId, Long ventaId) {
        Proforma proforma = obtenerOFallar(proformaId);
        proforma.setEstado(Proforma.EstadoProforma.CONVERTIDA);
        proforma.setVentaId(ventaId);
        proformaRepository.save(proforma);
    }

    /** Fachada pública para otros módulos (ventas, reportes). */
    /**
     * Para convertirla en venta: bloquea la proforma hasta que termine la transacción, así dos
     * solicitudes simultáneas no la convierten dos veces (la segunda espera y ve que ya está CONVERTIDA).
     */
    public Proforma obtenerParaConvertir(Long id) {
        return proformaRepository.bloquear(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Cotización no encontrada: " + id));
    }

    public Proforma obtenerPorId(Long id) {
        return obtenerOFallar(id);
    }

    private Proforma obtenerOFallar(Long id) {
        return proformaRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Cotización no encontrada: " + id));
    }
}
