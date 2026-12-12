package com.bomerp.ventas.venta.service;

import com.bomerp.seguridad.acceso.AccesoUsuario;
import com.bomerp.seguridad.acceso.DetalleHistorial;
import com.bomerp.config.PrecioDeLinea;
import com.bomerp.seguridad.descuento.TopeDescuentoService;
import com.bomerp.config.tipocambio.TipoCambioService;
import com.bomerp.ventas.tributos.DeduccionTributariaService;
import java.math.BigDecimal;
import com.bomerp.ventas.venta.dto.VentaResponseDTO;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.venta.event.VentaAnuladaEvent;
import com.bomerp.ventas.venta.event.VentaRegistradaEvent;
import com.bomerp.ventas.venta.event.RutinaMantenimiento;
import com.bomerp.catalogo.producto.entity.ClasificacionDetraccion;
import com.bomerp.ventas.tributos.TrabajoContratado;
import com.bomerp.ventas.detalleventa.entity.DetalleVenta;
import com.bomerp.ventas.venta.repository.VentaRepository;

import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.catalogo.producto.service.ProductoService;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.clientes.cliente.service.ClienteService;
import com.bomerp.proformas.proforma.entity.Proforma;
import com.bomerp.proformas.proforma.service.ProformaService;
import com.bomerp.proformas.itemproforma.entity.ItemProforma;
import com.bomerp.config.RecursoNoEncontradoException;
import com.bomerp.config.ReglaNegocioException;
import com.bomerp.config.StockInsuficienteException;

import org.springframework.beans.factory.ObjectProvider;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bomerp.config.paginacion.Orden;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;

@Service
@Transactional
@Slf4j
public class VentaService {
    @org.springframework.beans.factory.annotation.Value("${app.facturacion.modo:simulado}")
    private String modoEmision="simulado";
    @org.springframework.beans.factory.annotation.Value("${app.sunat.ambiente:}")
    private String ambienteSunat="";
    private String ambienteEmision(){
        if(!"sunat".equalsIgnoreCase(modoEmision))return "SIMULADO";
        return ambienteSunat==null||ambienteSunat.isBlank()?"NO_CONFIGURADO":ambienteSunat.toUpperCase(java.util.Locale.ROOT);
    }
    public void validarAmbienteConfirmado(String esperado){
        if(esperado!=null && !esperado.equals(ambienteEmision()))
            throw new ReglaNegocioException("El ambiente de emisión cambió. Vuelva a revisar antes de emitir el comprobante.");
    }

    private final VentaRepository ventaRepository;
    private final ProformaService proformaService;
    private final ClienteService clienteService;
    private final ProductoService productoService;
    private final TipoCambioService tipoCambioService;
    private final TopeDescuentoService topeDescuentoService;
    private final DeduccionTributariaService deduccionTributariaService;
    private final ApplicationEventPublisher eventos;

    /** Quién puede registrar una venta con fecha pasada (ADMIN o el permiso VENTA_FECHA_PASADA). */
    private final AccesoUsuario acceso;
    /**
     * ADR-008: el número de comprobante que viaja en VentaAnuladaEvent. Lo implementa Facturación, que a su vez
     * depende de Ventas: con ObjectProvider se resuelve al anular y no al construir (sin ciclo entre beans).
     */
    private final ObjectProvider<ComprobantesDeVenta> comprobantes;

    /** Una venta puede registrarse con su fecha real hasta tantos días atrás (auditoría M3). */
    public static final int DIAS_FECHA_PASADA = 30;

    private final ObjectProvider<VencimientosDeVenta> vencimientos;
    /** Dinero recibido por JD; excluye constancias y pagos anulados. No cambia la venta. */
    @Transactional(readOnly=true)
    public BigDecimal pagoDirectoHasta(Venta venta, LocalDate fecha) {
        if (venta.getId()==null || vencimientos==null) return BigDecimal.ZERO;
        var cobros=vencimientos.getIfAvailable();
        return cobros==null ? BigDecimal.ZERO : cobros.pagoDirectoHasta(venta.getId(),fecha);
    }
    public VentaService(VentaRepository ventaRepository,
                        ProformaService proformaService,
                        ClienteService clienteService,
                        ProductoService productoService,
                        TipoCambioService tipoCambioService,
                        TopeDescuentoService topeDescuentoService,
                        DeduccionTributariaService deduccionTributariaService,
                        ApplicationEventPublisher eventos,
                        AccesoUsuario acceso,
                        ObjectProvider<ComprobantesDeVenta> comprobantes) {
        this(ventaRepository,proformaService,clienteService,productoService,tipoCambioService,topeDescuentoService,deduccionTributariaService,eventos,acceso,comprobantes,null);
    }
    @org.springframework.beans.factory.annotation.Autowired
    public VentaService(VentaRepository ventaRepository,
                        ProformaService proformaService,
                        ClienteService clienteService,
                        ProductoService productoService,
                        TipoCambioService tipoCambioService,
                        TopeDescuentoService topeDescuentoService,
                        DeduccionTributariaService deduccionTributariaService,
                        ApplicationEventPublisher eventos,
                        AccesoUsuario acceso,
                        ObjectProvider<ComprobantesDeVenta> comprobantes, ObjectProvider<VencimientosDeVenta> vencimientos) {
        this.vencimientos=vencimientos;
        this.acceso = acceso;
        this.comprobantes = comprobantes;
        this.ventaRepository = ventaRepository;
        this.proformaService = proformaService;
        this.clienteService = clienteService;
        this.productoService = productoService;
        this.tipoCambioService = tipoCambioService;
        this.topeDescuentoService = topeDescuentoService;
        this.deduccionTributariaService = deduccionTributariaService;
        this.eventos = eventos;
    }

    /** Alta histórica explícita: sin stock, eventos, mantenimientos ni emisión. */
    public Venta guardarImportada(Venta venta) {
        if (!venta.esImportada()) throw new ReglaNegocioException("La carga histórica requiere identificar su origen.");
        return ventaRepository.saveAndFlush(venta);
    }

    public List<Venta> listarTodas() {
        return ventaRepository.findAll();
    }

    /**
     * ⭐ RF principal confirmado con Lisandro:
     * "Convertir una cotización aceptada en venta, sin reescribir los datos"
     *
     * Toma una Proforma ya ACEPTADA y genera la Venta correspondiente,
     * copiando cliente, items y montos — el usuario no vuelve a digitar
     * nada de lo que ya estaba en la proforma.
     *
     * Reglas de negocio:
     *  - La proforma debe estar ACEPTADA (409 si no).
     *  - La proforma no debe haberse convertido ya en venta (409 si ya existe).
     *  - Para productos con controlaStock() = true, el stock debe ser suficiente (409 si no).
     */
    public VentaResponseDTO convertirProformaEnVenta(Long proformaId, Venta.TipoPago tipoPago, Integer diasCredito) {
        return convertirProformaEnVenta(proformaId, tipoPago, diasCredito, null, null);
    }

    public VentaResponseDTO convertirProformaEnVenta(Long proformaId, Venta.TipoPago tipoPago, Integer diasCredito,
                                                     String vendedorId, String vendedorNombre) {
        return convertirProformaEnVenta(proformaId, tipoPago, diasCredito, vendedorId, vendedorNombre, null);
    }

    /**
     * @param vendedorId sub del JWT de quien registra · @param vendedorNombre su nombre de usuario
     * @param rutina     mantenimientos que se programan con la venta (null = ninguno)
     */
    public VentaResponseDTO convertirProformaEnVenta(Long proformaId, Venta.TipoPago tipoPago, Integer diasCredito,
                                                     String vendedorId, String vendedorNombre,
                                                     RutinaMantenimiento rutina) {
        return convertirProformaEnVenta(proformaId, tipoPago, diasCredito, vendedorId, vendedorNombre, rutina, null);
    }

    public record ResumenCredito(BigDecimal total, BigDecimal deduccion, BigDecimal neto,
            BigDecimal porcentaje, BigDecimal depositoSoles, String motivoDetraccion, String comprobante, String ambienteEmision) {}
    public record ProductoRevision(String nombre,int cantidad,BigDecimal precio,BigDecimal descuento) {}
    public record ResumenVentaPrevia(BigDecimal total, String comprobante, String moneda,
            BigDecimal porcentaje, BigDecimal detraccion, BigDecimal depositoSoles, BigDecimal pagoJD, String motivoDetraccion, String ambienteEmision,
            List<ProductoRevision> productos) {
        public ResumenVentaPrevia(BigDecimal total,String comprobante,String moneda,BigDecimal porcentaje,BigDecimal detraccion,
                BigDecimal depositoSoles,BigDecimal pagoJD,String motivoDetraccion,String ambienteEmision) {
            this(total,comprobante,moneda,porcentaje,detraccion,depositoSoles,pagoJD,motivoDetraccion,ambienteEmision,List.of());
        }
    }
    private List<ProductoRevision> productosRevision(Venta v) {
        return v.getDetalles().stream().map(d->new ProductoRevision(d.getDescripcion(),d.getCantidad(),d.getPrecioUnitario(),d.getDescuentoPorcentaje())).toList();
    }

    /** Consulta sin guardar ventas, descontar stock ni emitir eventos/comprobantes. */
    @Transactional(readOnly = true)
    public ResumenVentaPrevia resumenDirecta(Long clienteId, List<ItemVentaDTO> items,
            Venta.Moneda moneda, BigDecimal tipoCambio, LocalDate fechaVenta) {
        return resumenDirecta(clienteId,items,moneda,tipoCambio,fechaVenta,null);
    }
    @Transactional(readOnly=true)
    public ResumenVentaPrevia resumenDirecta(Long clienteId, List<ItemVentaDTO> items,
            Venta.Moneda moneda, BigDecimal tipoCambio, LocalDate fechaVenta, ClasificacionDetraccion clasificacion) {
        return resumenDirecta(clienteId,items,moneda,tipoCambio,fechaVenta,clasificacion,null);
    }
    public ResumenVentaPrevia resumenDirecta(Long clienteId, List<ItemVentaDTO> items,
            Venta.Moneda moneda, BigDecimal tipoCambio, LocalDate fechaVenta, ClasificacionDetraccion clasificacion, TrabajoContratado trabajo) {
        if (items == null || items.isEmpty()) throw new IllegalArgumentException("Agregue al menos un producto.");
        Cliente cliente = clienteService.obtenerPorId(clienteId);
        List<Producto> productos = items.stream().map(i -> productoService.obtenerPorId(i.productoId())).toList();
        Venta.Moneda divisa = moneda != null ? moneda : Venta.Moneda.valueOf(productos.getFirst().getMoneda().name());
        LocalDate fecha = resolverFechaVenta(fechaVenta);
        boolean conversion = productos.stream().anyMatch(p -> !p.getMoneda().name().equals(divisa.name()));
        BigDecimal tc = conversion ? tipoCambioService.resolver(tipoCambio, fecha)
                : tipoCambioService.resolverSiSePuede(tipoCambio, fecha);
        Venta venta = new Venta();
        venta.setCliente(cliente); venta.setMoneda(divisa); venta.setTipoCambio(tc);
        for (int i = 0; i < items.size(); i++) {
            var item = items.get(i); var producto = productos.get(i);
            if (item.cantidad() == null || item.cantidad() <= 0) throw new IllegalArgumentException("Indique una cantidad mayor que cero.");
            BigDecimal catalogo = TipoCambioService.convertir(producto.calcularPrecioVenta(), producto.getMoneda().name(), divisa.name(), tc);
            var precio = PrecioDeLinea.resolver(catalogo, item.precioUnitario(), item.motivoPrecio(), producto.getNombre(),
                    simbolo(divisa.name()), item.precioUnitario() != null && acceso.puedeEditarPrecios(), acceso.usuarioActual());
            venta.agregarDetalle(new DetalleVenta(producto, item.cantidad(), precio.precioUnitario(),
                    topeDescuentoService.validar(item.descuentoPorcentaje())));
        }
        deduccionTributariaService.aplicarGuiada(venta,clasificacion,null,trabajo);
        return new ResumenVentaPrevia(venta.calcularTotal(), cliente.usaRuc() ? "Factura" : "Boleta",
                divisa.name(), venta.getPorcentajeDeduccion(), venta.getMontoDeduccion(), venta.getMontoDetraccionSoles(), venta.calcularNetoACobrar(), deduccionTributariaService.motivo(venta),ambienteEmision(),productosRevision(venta));
    }
    @Transactional(readOnly=true)
    public ResumenCredito creditoDeProforma(Long id) {
        return creditoDeProforma(id,null);
    }
    @Transactional(readOnly=true)
    public ResumenCredito creditoDeProforma(Long id, ClasificacionDetraccion clasificacion) {
        return creditoDeProforma(id,clasificacion,null);
    }
    public ResumenCredito creditoDeProforma(Long id, ClasificacionDetraccion clasificacion, TrabajoContratado trabajo) {
        var p=proformaService.obtenerPorId(id); var v=new Venta();
        v.setCliente(p.getCliente());v.setMoneda(Venta.Moneda.valueOf(p.getMoneda().name()));v.setTipoCambio(p.getTipoCambio());
        for(var i:p.getItems()) v.agregarDetalle(new DetalleVenta(i.getProducto(),i.getCantidad(),i.getPrecioUnitario(),i.getDescuentoPorcentaje()));
        var elegida = clasificacion != null ? clasificacion
                : p.getCotizacion() != null && p.getCotizacion().getClasificacionDetraccion() != null
                    ? p.getCotizacion().getClasificacionDetraccion() : ClasificacionDetraccion.NO_SUJETO;
        deduccionTributariaService.aplicarGuiada(v,elegida,p.getCotizacion()!=null && elegida==p.getCotizacion().getClasificacionDetraccion()
                ?p.getCotizacion().getPorcentajeDetraccion():null,trabajo);
        return new ResumenCredito(v.calcularTotal(),v.getMontoDeduccion(),v.calcularNetoACobrar(),v.getPorcentajeDeduccion(),v.getMontoDetraccionSoles(),deduccionTributariaService.motivo(v),p.getCliente().usaRuc()?"Factura":"Boleta",ambienteEmision());
    }
    /** @param fechaVenta fecha real de la venta (null = hoy); ver resolverFechaVenta */
    public VentaResponseDTO convertirProformaEnVenta(Long proformaId, Venta.TipoPago tipoPago, Integer diasCredito,
                                                     String vendedorId, String vendedorNombre,
                                                     RutinaMantenimiento rutina, LocalDate fechaVenta) {
        return convertirProformaEnVenta(proformaId,tipoPago,diasCredito,vendedorId,vendedorNombre,rutina,fechaVenta,null);
    }
    public VentaResponseDTO convertirProformaEnVenta(Long proformaId, Venta.TipoPago tipoPago, Integer diasCredito,
            String vendedorId, String vendedorNombre, RutinaMantenimiento rutina, LocalDate fechaVenta,
            List<com.bomerp.ventas.venta.entity.CuotaCredito> cuotas) {

        return convertirProformaEnVenta(proformaId,tipoPago,diasCredito,vendedorId,vendedorNombre,rutina,fechaVenta,cuotas,null);
    }
    public VentaResponseDTO convertirProformaEnVenta(Long proformaId, Venta.TipoPago tipoPago, Integer diasCredito,
            String vendedorId, String vendedorNombre, RutinaMantenimiento rutina, LocalDate fechaVenta,
            List<com.bomerp.ventas.venta.entity.CuotaCredito> cuotas, ClasificacionDetraccion clasificacion) {
        return convertirProformaEnVenta(proformaId,tipoPago,diasCredito,vendedorId,vendedorNombre,rutina,fechaVenta,cuotas,clasificacion,null);
    }
    public VentaResponseDTO convertirProformaEnVenta(Long proformaId, Venta.TipoPago tipoPago, Integer diasCredito,
            String vendedorId, String vendedorNombre, RutinaMantenimiento rutina, LocalDate fechaVenta,
            List<com.bomerp.ventas.venta.entity.CuotaCredito> cuotas, ClasificacionDetraccion clasificacion, TrabajoContratado trabajo) {

        log.info("Iniciando transaccion: Convertir Cotización {} en Venta", proformaId);
        LocalDate fecha = resolverFechaVenta(fechaVenta);

        Proforma proforma = proformaService.obtenerParaConvertir(proformaId);   // bloqueada hasta el final

        // ── Regla 1: Solo ACEPTADA se puede convertir ──────────────────────
        if (proforma.getEstado() == Proforma.EstadoProforma.CONVERTIDA) {
            throw new ReglaNegocioException("La cotización #" + proformaId + " ya fue convertida en la venta #"
                    + proforma.getVentaId() + ".");
        }
        if (proforma.getEstado() != Proforma.EstadoProforma.ACEPTADA) {
            throw new ReglaNegocioException(
                    "Solo se puede convertir una cotización ACEPTADA. Estado actual: "
                            + proforma.getEstado());
        }

        // ── Regla 2: Evitar doble conversión ────────────────────────────────
        if (ventaRepository.existsByProformaOrigenId(proformaId)) {
            throw new ReglaNegocioException(
                    "La cotización #" + proformaId + " ya fue convertida en venta anteriormente.");
        }

        // ── Regla 3: stock suficiente (sumando el mismo producto en varias líneas) y descuento,
        //    con los productos bloqueados para que otra venta simultánea no use el mismo stock ────
        java.util.Map<Long, Integer> cantidades = new java.util.HashMap<>();
        for (ItemProforma item : proforma.getItems()) {
            cantidades.merge(item.getProducto().getId(), item.getCantidad(), Integer::sum);
        }
        productoService.descontarStock(cantidades);

        Venta venta = new Venta();
        venta.setCliente(proforma.getCliente());
        venta.setProformaOrigen(proforma);
        venta.setFechaVenta(fecha);
        venta.setVendedorId(vendedorId);
        venta.setVendedorNombre(vendedorNombre);
        venta.setTipoPago(tipoPago);
        venta.setMoneda(Venta.Moneda.valueOf(proforma.getMoneda().name()));
        // Se respeta el monto cotizado: mismo tipo de cambio que la proforma, aunque hoy sea otro
        venta.setTipoCambio(proforma.getTipoCambio());

        aplicarFormaPago(venta, tipoPago, diasCredito);

        for (ItemProforma item : proforma.getItems()) {
            Producto producto = item.getProducto();
            // Se respeta también el descuento negociado en la proforma, y el precio si se editó al cotizar
            DetalleVenta detalle = new DetalleVenta(
                    producto, item.getCantidad(), item.getPrecioUnitario(), item.getDescuentoPorcentaje());
            detalle.setDescripcion(item.nombreParaCotizacion());
            if (item.precioEditado()) {
                detalle.setPrecioCatalogo(item.getPrecioCatalogo());
                detalle.setPrecioEditadoPor(item.getPrecioEditadoPor());
                detalle.setMotivoPrecio(item.getMotivoPrecio());
                DetalleHistorial.anotar("Precio editado en la cotización por " + item.getPrecioEditadoPor() + ": "
                        + new PrecioDeLinea(item.getPrecioUnitario(), item.getPrecioCatalogo(), item.getPrecioEditadoPor(),
                        item.getMotivoPrecio()).paraHistorial(producto.getNombre(), simbolo(venta.getMoneda().name())));
            }
            venta.agregarDetalle(detalle);
        }

        var elegida = clasificacion != null ? clasificacion
                : proforma.getCotizacion() != null && proforma.getCotizacion().getClasificacionDetraccion() != null
                    ? proforma.getCotizacion().getClasificacionDetraccion() : ClasificacionDetraccion.NO_SUJETO;
        deduccionTributariaService.aplicarGuiada(venta,elegida,proforma.getCotizacion()!=null && elegida==proforma.getCotizacion().getClasificacionDetraccion()
                ?proforma.getCotizacion().getPorcentajeDetraccion():null,trabajo);
        venta.pactarCuotas(cuotas);
        ajustarContadoConDeduccion(venta);
        RutinaMantenimiento rutinaValida = validarRutina(venta, rutina);
        Venta ventaGuardada = ventaRepository.save(venta);
        proformaService.marcarConvertida(proformaId, ventaGuardada.getId());
        // Postventa programa los mantenimientos y Facturación emite el comprobante (ADR-002)
        eventos.publishEvent(new VentaRegistradaEvent(ventaGuardada.getId(), rutinaValida));

        log.info("Transaccion exitosa: Venta registrada con ID {}", ventaGuardada.getId());
        return respuesta(ventaGuardada);
    }

    /**
     * Venta directa, sin proforma previa
     * (RF: la empresa también vende sin cotizar antes).
     *
     * Reglas de negocio:
     *  - Para productos con controlaStock() = true, el stock debe ser suficiente (409 si no).
     */
    public VentaResponseDTO registrarVentaDirecta(Long clienteId, List<ItemVentaDTO> items,
                                                  Venta.TipoPago tipoPago, Integer diasCredito) {
        return registrarVentaDirecta(clienteId, items, tipoPago, diasCredito, null, null);
    }

    public VentaResponseDTO registrarVentaDirecta(Long clienteId, List<ItemVentaDTO> items,
                                                  Venta.TipoPago tipoPago, Integer diasCredito,
                                                  Venta.Moneda monedaVenta, BigDecimal tipoCambio) {
        return registrarVentaDirecta(clienteId, items, tipoPago, diasCredito, monedaVenta, tipoCambio, null, null);
    }

    public VentaResponseDTO registrarVentaDirecta(Long clienteId, List<ItemVentaDTO> items,
                                                  Venta.TipoPago tipoPago, Integer diasCredito,
                                                  Venta.Moneda monedaVenta, BigDecimal tipoCambio,
                                                  String vendedorId, String vendedorNombre) {
        return registrarVentaDirecta(clienteId, items, tipoPago, diasCredito, monedaVenta, tipoCambio,
                vendedorId, vendedorNombre, null);
    }

    public VentaResponseDTO registrarVentaDirecta(Long clienteId, List<ItemVentaDTO> items,
                                                  Venta.TipoPago tipoPago, Integer diasCredito,
                                                  Venta.Moneda monedaVenta, BigDecimal tipoCambio,
                                                  String vendedorId, String vendedorNombre,
                                                  RutinaMantenimiento rutina) {
        return registrarVentaDirecta(clienteId, items, tipoPago, diasCredito, monedaVenta, tipoCambio,
                vendedorId, vendedorNombre, rutina, null);
    }

    /**
     * @param monedaVenta moneda en la que se cobra (null = la del primer producto)
     * @param tipoCambio  soles por dólar negociado (null = venta SUNAT del día)
     * @param rutina      mantenimientos que se programan con la venta (null = ninguno)
     * @param fechaVenta  fecha real de la venta (null = hoy); ver resolverFechaVenta
     */
    public VentaResponseDTO registrarVentaDirecta(Long clienteId, List<ItemVentaDTO> items,
                                                  Venta.TipoPago tipoPago, Integer diasCredito,
                                                  Venta.Moneda monedaVenta, BigDecimal tipoCambio,
                                                  String vendedorId, String vendedorNombre,
                                                  RutinaMantenimiento rutina, LocalDate fechaVenta) {
        return registrarVentaDirecta(clienteId,items,tipoPago,diasCredito,monedaVenta,tipoCambio,vendedorId,vendedorNombre,rutina,fechaVenta,null);
    }
    public VentaResponseDTO registrarVentaDirecta(Long clienteId, List<ItemVentaDTO> items,
                                                  Venta.TipoPago tipoPago, Integer diasCredito,
                                                  Venta.Moneda monedaVenta, BigDecimal tipoCambio,
                                                  String vendedorId, String vendedorNombre,
                                                  RutinaMantenimiento rutina, LocalDate fechaVenta, List<com.bomerp.ventas.venta.entity.CuotaCredito> cuotas) {
        return registrarVentaDirecta(clienteId,items,tipoPago,diasCredito,monedaVenta,tipoCambio,vendedorId,vendedorNombre,rutina,fechaVenta,cuotas,null);
    }
    public VentaResponseDTO registrarVentaDirecta(Long clienteId, List<ItemVentaDTO> items,
            Venta.TipoPago tipoPago, Integer diasCredito, Venta.Moneda monedaVenta, BigDecimal tipoCambio,
            String vendedorId, String vendedorNombre, RutinaMantenimiento rutina, LocalDate fechaVenta,
            List<com.bomerp.ventas.venta.entity.CuotaCredito> cuotas, ClasificacionDetraccion clasificacion) {
        return registrarVentaDirecta(clienteId,items,tipoPago,diasCredito,monedaVenta,tipoCambio,vendedorId,vendedorNombre,rutina,fechaVenta,cuotas,clasificacion,null);
    }
    public VentaResponseDTO registrarVentaDirecta(Long clienteId, List<ItemVentaDTO> items,
            Venta.TipoPago tipoPago, Integer diasCredito, Venta.Moneda monedaVenta, BigDecimal tipoCambio,
            String vendedorId, String vendedorNombre, RutinaMantenimiento rutina, LocalDate fechaVenta,
            List<com.bomerp.ventas.venta.entity.CuotaCredito> cuotas, ClasificacionDetraccion clasificacion, TrabajoContratado trabajo) {
        log.info("Iniciando transaccion: Registrar Venta directa para Cliente ID {}", clienteId);
        LocalDate fecha = resolverFechaVenta(fechaVenta);

        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("La venta debe tener al menos un producto.");
        }
        for (ItemVentaDTO itemDTO : items) {
            if (itemDTO.productoId() == null || itemDTO.cantidad() == null || itemDTO.cantidad() <= 0) {
                throw new IllegalArgumentException("Cada línea debe tener un producto y una cantidad mayor que cero.");
            }
        }

        Cliente cliente = clienteService.obtenerPorId(clienteId);
        List<BigDecimal> descuentos = items.stream()
                .map(i -> topeDescuentoService.validar(i.descuentoPorcentaje())).toList();

        // ── Regla: stock suficiente sumando el mismo producto en varias líneas, y descuento con los
        //    productos bloqueados (otra venta simultánea espera su turno). Si algo falla después,
        //    la transacción devuelve el stock. ────────────────────────────────
        List<Producto> productos = new java.util.ArrayList<>();
        java.util.Map<Long, Integer> cantidades = new java.util.HashMap<>();
        for (ItemVentaDTO itemDTO : items) {
            productos.add(productoService.obtenerPorId(itemDTO.productoId()));
            cantidades.merge(itemDTO.productoId(), itemDTO.cantidad(), Integer::sum);
        }
        productoService.descontarStock(cantidades);

        // ── Moneda y tipo de cambio ──────────────────────────────────────────
        // Se puede vender en soles o en dólares sin importar la moneda de cada producto:
        // los precios se convierten con el tipo de cambio, que queda guardado en la venta.
        Venta.Moneda moneda = monedaVenta != null ? monedaVenta
                : Venta.Moneda.valueOf(productos.get(0).getMoneda().name());
        boolean requiereConversion = productos.stream().anyMatch(p -> !p.getMoneda().name().equals(moneda.name()));
        // El tipo de cambio SUNAT es el del día de la venta (con fecha pasada, el de ese día)
        BigDecimal tc = requiereConversion
                ? tipoCambioService.resolver(tipoCambio, fecha)              // obligatorio: 503 si SUNAT no responde y no se escribió
                : tipoCambioService.resolverSiSePuede(tipoCambio, fecha);    // solo como referencia

        Venta venta = prepararVentaDirecta(cliente, fecha, tipoPago, diasCredito, moneda, tc, vendedorId, vendedorNombre);
        String editor = vendedorNombre != null ? vendedorNombre : acceso.usuarioActual();
        for (int i = 0; i < items.size(); i++) {
            ItemVentaDTO itemDTO = items.get(i);
            Producto producto = productos.get(i);

            BigDecimal catalogo = TipoCambioService.convertir(producto.calcularPrecioVenta(),
                    producto.getMoneda().name(), moneda.name(), tc);
            // Precio editado al registrar (auditoría M1): solo sube, con motivo y permiso; el catálogo no cambia
            PrecioDeLinea precio = PrecioDeLinea.resolver(catalogo, itemDTO.precioUnitario(), itemDTO.motivoPrecio(),
                    producto.getNombre(), simbolo(moneda.name()), itemDTO.precioUnitario() != null && acceso.puedeEditarPrecios(),
                    editor);
            DetalleVenta detalle = new DetalleVenta(producto, itemDTO.cantidad(), precio.precioUnitario(), descuentos.get(i));
            detalle.aplicarPrecio(precio);
            if (precio.editado()) {
                DetalleHistorial.anotar("Editó el precio de " + precio.paraHistorial(producto.getNombre(), simbolo(moneda.name())));
            }
            venta.agregarDetalle(detalle);
        }

        return guardarVentaDirecta(venta, rutina, cuotas, clasificacion,trabajo);
    }

    /** Factura una visita al importe unitario pactado en el contrato de la orden. */
    public VentaResponseDTO registrarVisitaDeContrato(Long clienteId, Long productoId, BigDecimal montoVisita,
                                                   Venta.Moneda moneda, Venta.TipoPago tipoPago, Integer diasCredito,
                                                   BigDecimal tipoCambio, String vendedorId, String vendedorNombre,
                                                   ClasificacionDetraccion clasificacion, TrabajoContratado trabajo) {
        TrabajoContratado.validar(trabajo,clasificacion);
        Venta venta=prepararVisitaDeContrato(clienteId,productoId,montoVisita,moneda,tipoPago,diasCredito,tipoCambio,vendedorId,vendedorNombre);
        return guardarVentaDirecta(venta,null,null,clasificacion,trabajo);
    }

    @Transactional(readOnly=true)
    public ResumenVentaPrevia resumenVisitaDeContrato(Long clienteId, Long productoId, BigDecimal montoVisita,
            Venta.Moneda moneda, Venta.TipoPago tipoPago, Integer diasCredito, BigDecimal tipoCambio,
            ClasificacionDetraccion clasificacion, TrabajoContratado trabajo) {
        TrabajoContratado.validar(trabajo,clasificacion);
        Venta venta=prepararVisitaDeContrato(clienteId,productoId,montoVisita,moneda,tipoPago,diasCredito,tipoCambio,null,null);
        deduccionTributariaService.aplicarGuiada(venta,clasificacion,null,trabajo);
        return new ResumenVentaPrevia(venta.calcularTotal(),venta.getCliente().usaRuc()?"Factura":"Boleta",moneda.name(),
                venta.getPorcentajeDeduccion(),venta.getMontoDeduccion(),venta.getMontoDetraccionSoles(),venta.calcularNetoACobrar(),
                deduccionTributariaService.motivo(venta),ambienteEmision(),productosRevision(venta));
    }

    private Venta prepararVisitaDeContrato(Long clienteId, Long productoId, BigDecimal montoVisita,
            Venta.Moneda moneda, Venta.TipoPago tipoPago, Integer diasCredito,
            BigDecimal tipoCambio, String vendedorId, String vendedorNombre) {
        Producto servicio = productoService.obtenerPorId(productoId);
        if (!servicio.esServicio()) {
            throw new IllegalArgumentException("Seleccione un servicio de mano de obra para facturar la visita.");
        }
        if (montoVisita == null || montoVisita.signum() <= 0 || moneda == null) {
            throw new ReglaNegocioException("El contrato debe tener un monto por visita y una moneda válidos.");
        }
        Cliente cliente = clienteService.obtenerPorId(clienteId);
        LocalDate fecha = LocalDate.now();
        BigDecimal tc = moneda == Venta.Moneda.DOLARES || servicio.getMoneda() == Producto.Moneda.DOLARES
                ? tipoCambioService.resolver(tipoCambio, fecha)
                : tipoCambioService.resolverSiSePuede(tipoCambio, fecha);
        Venta venta = prepararVentaDirecta(cliente, fecha, tipoPago, diasCredito, moneda, tc, vendedorId, vendedorNombre);
        venta.agregarDetalle(new DetalleVenta(servicio, 1, montoVisita, BigDecimal.ZERO));
        return venta;
    }

    private Venta prepararVentaDirecta(Cliente cliente, LocalDate fecha, Venta.TipoPago tipoPago,
                                      Integer diasCredito, Venta.Moneda moneda, BigDecimal tipoCambio,
                                      String vendedorId, String vendedorNombre) {
        Venta venta = new Venta();
        venta.setCliente(cliente);
        venta.setFechaVenta(fecha);
        venta.setVendedorId(vendedorId);
        venta.setVendedorNombre(vendedorNombre);
        venta.setTipoPago(tipoPago);
        venta.setMoneda(moneda);
        venta.setTipoCambio(tipoCambio);
        aplicarFormaPago(venta, tipoPago, diasCredito);
        return venta;
    }

    private VentaResponseDTO guardarVentaDirecta(Venta venta, RutinaMantenimiento rutina) {
        return guardarVentaDirecta(venta,rutina,null);
    }
    private VentaResponseDTO guardarVentaDirecta(Venta venta, RutinaMantenimiento rutina, List<com.bomerp.ventas.venta.entity.CuotaCredito> cuotas) {
        return guardarVentaDirecta(venta,rutina,cuotas,null);
    }
    private VentaResponseDTO guardarVentaDirecta(Venta venta, RutinaMantenimiento rutina,
            List<com.bomerp.ventas.venta.entity.CuotaCredito> cuotas, ClasificacionDetraccion clasificacion) {
        return guardarVentaDirecta(venta,rutina,cuotas,clasificacion,null);
    }
    private VentaResponseDTO guardarVentaDirecta(Venta venta, RutinaMantenimiento rutina,
            List<com.bomerp.ventas.venta.entity.CuotaCredito> cuotas, ClasificacionDetraccion clasificacion, TrabajoContratado trabajo) {
        deduccionTributariaService.aplicarGuiada(venta,clasificacion,null,trabajo);
        ajustarContadoConDeduccion(venta);
        venta.pactarCuotas(cuotas);
        RutinaMantenimiento rutinaValida = validarRutina(venta, rutina);
        Venta ventaGuardada = ventaRepository.save(venta);
        // Postventa programa los mantenimientos y Facturación emite el comprobante (ADR-002)
        eventos.publishEvent(new VentaRegistradaEvent(ventaGuardada.getId(), rutinaValida));

        log.info("Transaccion exitosa: Venta registrada con ID {} en {} (tipo de cambio {})",
                ventaGuardada.getId(), ventaGuardada.getMoneda(), ventaGuardada.getTipoCambio());
        return respuesta(ventaGuardada);
    }

    /**
     * Fecha de la venta (auditoría M3). Sin fecha, hoy. Con otra fecha: nunca futura, hasta DIAS_FECHA_PASADA días
     * atrás y solo para el ADMIN o quien tenga el permiso VENTA_FECHA_PASADA (403 si no). Es la fecha de la
     * operación: con ella se cuentan los reportes, el crédito, el tipo de cambio y los mantenimientos. El
     * comprobante sale igual con fecha de hoy, así que siempre está dentro del plazo de 3 días de SUNAT.
     */
    LocalDate resolverFechaVenta(LocalDate pedida) {
        LocalDate hoy = LocalDate.now();
        if (pedida == null || pedida.equals(hoy)) return hoy;
        if (pedida.isAfter(hoy)) {
            throw new IllegalArgumentException("La fecha de la venta no puede ser futura.");
        }
        if (pedida.isBefore(hoy.minusDays(DIAS_FECHA_PASADA))) {
            throw new IllegalArgumentException("La fecha de la venta puede ser de hasta " + DIAS_FECHA_PASADA
                    + " días atrás (desde el " + hoy.minusDays(DIAS_FECHA_PASADA) + ").");
        }
        if (!acceso.puedeRegistrarVentasConFechaPasada()) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,
                    "No tiene permiso para registrar ventas con fecha pasada. El administrador puede dárselo en "
                            + "Configuración › Usuarios y permisos.");
        }
        return pedida;
    }

    /**
     * Rutina elegida con el botón "Implementar rutinas de mantenimiento": solo para ventas con equipos de
     * climatización o refrigeración, cada 1 a 12 meses, de 1 a 24 visitas y la primera desde el día
     * de la venta (sin fecha: la venta más la frecuencia). Devuelve la rutina con la primera fecha resuelta.
     */
    static RutinaMantenimiento validarRutina(Venta venta, RutinaMantenimiento rutina) {
        if (rutina == null) return null;
        boolean conEquipos = venta.getDetalles().stream().anyMatch(d -> d.getProducto().requiereMantenimiento());
        if (!conEquipos) {
            throw new ReglaNegocioException("Las rutinas de mantenimiento son para ventas con equipos de "
                    + "climatización o refrigeración.");
        }
        Integer frecuencia = rutina.frecuenciaMeses();
        if (frecuencia == null || frecuencia < 1 || frecuencia > RutinaMantenimiento.MAX_FRECUENCIA_MESES) {
            throw new IllegalArgumentException("La frecuencia del mantenimiento debe estar entre 1 y "
                    + RutinaMantenimiento.MAX_FRECUENCIA_MESES + " meses.");
        }
        Integer visitas = rutina.visitas();
        if (visitas == null || visitas < 1 || visitas > RutinaMantenimiento.MAX_VISITAS) {
            throw new IllegalArgumentException("La rutina debe tener entre 1 y " + RutinaMantenimiento.MAX_VISITAS + " visitas.");
        }
        LocalDate primera = rutina.primeraVisita() != null ? rutina.primeraVisita()
                : venta.getFechaVenta().plusMonths(frecuencia);
        if (primera.isBefore(venta.getFechaVenta())) {
            throw new IllegalArgumentException("La primera visita no puede ser anterior a la fecha de la venta.");
        }
        return new RutinaMantenimiento(frecuencia, visitas, primera);
    }

    private java.util.function.Function<Venta,VentaResponseDTO> mapeadorReporte(List<Venta> ventas) {
        var documentos=comprobantes.getIfAvailable();
        var lineas=documentos==null ? java.util.Map.<Long,ComprobantesDeVenta.DevolucionLinea>of()
                : documentos.devolucionesDeVentas(ventas.stream().map(Venta::getId).filter(java.util.Objects::nonNull).toList());
        var cobros=vencimientos==null ? null : vencimientos.getIfAvailable();
        var pagos=cobros==null ? null : cobros.pagosDeVentas(ventas);
        return v->VentaResponseDTO.desdeEntidad(v,lineas,pagos==null ? null : pagos.getOrDefault(v.getId(),BigDecimal.ZERO));
    }
    private List<VentaResponseDTO> respuestas(List<Venta> ventas) { return ventas.stream().map(mapeadorReporte(ventas)).toList(); }
    private VentaResponseDTO respuesta(Venta venta) { return mapeadorReporte(List.of(venta)).apply(venta); }

    /** Detalle individual: usa los mismos importes vigentes y pagos que el reporte. */
    @Transactional(readOnly = true)
    public VentaResponseDTO detalle(Long ventaId) {
        return respuesta(obtenerPorId(ventaId));
    }


    /** RNF: seguimiento de cobranza — ventas a crédito vencidas */
    @Transactional(readOnly = true)
    public List<VentaResponseDTO> listarVentasConPagoAtrasado() {
        if(vencimientos!=null && vencimientos.getIfAvailable()!=null) return respuestas(ventaRepository.findAllById(vencimientos.getObject().ventasConCuotasVencidas()));

        return respuestas(ventaRepository.findByEstadoAndEstadoPagoAndFechaLimitePagoBefore(
                        Venta.EstadoVenta.REGISTRADA, Venta.EstadoPago.PENDIENTE, LocalDate.now()));
    }

    /**
     * Reporte de ventas para el controller. El DTO lee los detalles (LAZY), así que se arma aquí,
     * dentro de la transacción, y no en el controller (guía S3, 2.7).
     */
    @Transactional(readOnly = true)
    public List<VentaResponseDTO> listar(Venta.EstadoVenta estado, LocalDate desde, LocalDate hasta, Long clienteId) {
        return respuestas(buscar(estado, desde, hasta, clienteId));
    }

    @Transactional(readOnly = true)
    public List<Venta> buscar(Venta.EstadoVenta estado, LocalDate desde, LocalDate hasta) {
        return buscar(estado, desde, hasta, null);
    }

    /** Igual que el reporte, con filtro opcional por cliente (historial del cliente). */
    @Transactional(readOnly = true)
    /** Totales de las ventas REGISTRADAS de una moneda (las anuladas no son ingreso). */
    public record ResumenMoneda(String moneda, long cantidad, BigDecimal montoTotal, BigDecimal ticketPromedio) {}

    /** Una página del reporte, con el resumen calculado sobre TODAS las ventas del filtro (no solo la página). */
    public record ReporteVentas(com.bomerp.config.paginacion.Pagina<VentaResponseDTO> ventas, List<ResumenMoneda> resumen,
                                long anuladas) {}

    /** Orden de siempre: la más nueva primero. */
    private static final Comparator<Venta> RECIENTES_PRIMERO =
            Comparator.comparing(Venta::getFechaVenta).thenComparing(Venta::getId).reversed();

    /**
     * Columnas que la pantalla de Ventas puede ordenar (clic en el encabezado). El total se compara en
     * soles, con el tipo de cambio de cada venta en dólares (o el de hoy, si la venta no lo guardó).
     */
    private static Map<String, Orden.Campo<Venta>> camposOrden(BigDecimal tipoCambioHoy) {
        return Map.of(
                "id", Orden.valor(Venta::getId),
                "cliente", Orden.texto((Venta v) -> v.getCliente().getNombreORazonSocial()),
                "fecha", Orden.valor(Venta::getFechaVenta),
                "estado", Orden.texto((Venta v) -> v.getEstado().name()),
                "total", Orden.valor((Venta v) -> Orden.enSoles(v.calcularImporteVigente(), v.getMoneda() == Venta.Moneda.DOLARES,
                        v.getTipoCambio(), tipoCambioHoy)));
    }

    /** @param orden columna y dirección, p. ej. "cliente,asc" (null = la más nueva primero) */
    @Transactional(readOnly = true)
    public ReporteVentas reportePagina(Venta.EstadoVenta estado, LocalDate desde, LocalDate hasta, Long clienteId,
                                       Integer pagina, Integer tamano, String orden) {
        return reportePagina(estado, desde, hasta, clienteId, pagina, tamano, orden, com.bomerp.config.datos.FiltroDatos.TODOS);
    }

    @Transactional(readOnly = true)
    public ReporteVentas reportePagina(Venta.EstadoVenta estado, LocalDate desde, LocalDate hasta, Long clienteId,
            Integer pagina, Integer tamano, String orden, com.bomerp.config.datos.FiltroDatos datos) {
        List<Venta> todas = buscar(estado, desde, hasta, clienteId).stream()
                .filter(v -> datos.incluye(v.getCliente().getNombreORazonSocial())).toList();
        List<ResumenMoneda> resumen = new java.util.ArrayList<>();
        for (Venta.Moneda moneda : Venta.Moneda.values()) {
            List<Venta> vigentes = todas.stream()
                    .filter(v -> v.getEstado() == Venta.EstadoVenta.REGISTRADA && v.getMoneda() == moneda).toList();
            if (vigentes.isEmpty()) continue;
            BigDecimal monto = vigentes.stream().map(Venta::calcularImporteVigente).reduce(BigDecimal.ZERO, BigDecimal::add);
            resumen.add(new ResumenMoneda(moneda.name(), vigentes.size(), monto,
                    monto.divide(BigDecimal.valueOf(vigentes.size()), 2, java.math.RoundingMode.HALF_UP)));
        }
        long anuladas = todas.stream().filter(v -> v.getEstado() == Venta.EstadoVenta.ANULADA).count();
        BigDecimal tipoCambioHoy = Orden.pide(orden, "total") ? tipoCambioService.resolverSiSePuede(null) : null;
        List<Venta> ordenadas = Orden.ordenar(todas, orden, camposOrden(tipoCambioHoy), RECIENTES_PRIMERO);
        return new ReporteVentas(com.bomerp.config.paginacion.Pagina.deLista(ordenadas,
                com.bomerp.config.paginacion.Pagina.pedido(pagina, tamano), mapeadorReporte(ordenadas)), resumen, anuladas);
    }

    public List<Venta> buscar(Venta.EstadoVenta estado, LocalDate desde, LocalDate hasta, Long clienteId) {
        if (desde != null && hasta != null && desde.isAfter(hasta)) {
            throw new IllegalArgumentException("La fecha 'desde' no puede ser posterior a 'hasta'.");
        }
        if (clienteId != null) {
            clienteService.obtenerPorId(clienteId);   // 404 si el cliente no existe
        }
        return ventaRepository.buscar(estado, desde, hasta, clienteId);
    }

    /** Fachada para el kardex (Inventario): líneas vendidas de un producto. */
    @Transactional(readOnly = true)
    public List<DetalleVenta> detallesDeProducto(Long productoId) {
        return ventaRepository.detallesDeProducto(productoId);
    }

    /**
     * Fachada para Cobranza: la venta pasa a PAGADO cuando sus abonos cubren el total.
     * No tiene endpoint propio (auditoría A7): un pago siempre entra como cobro.
     */
    public VentaResponseDTO marcarComoPagada(Long ventaId) {
        Venta venta = obtenerPorId(ventaId);
        if (venta.getEstado() == Venta.EstadoVenta.ANULADA) {
            throw new ReglaNegocioException("No se puede cobrar la venta #" + ventaId + ": está ANULADA.");
        }
        if (venta.getEstadoPago() == Venta.EstadoPago.PAGADO) {
            throw new ReglaNegocioException("La venta #" + ventaId + " ya está PAGADA.");
        }
        venta.setEstadoPago(Venta.EstadoPago.PAGADO);
        return respuesta(ventaRepository.save(venta));
    }

    /**
     * Fachada para Cobranza: al anular un cobro, la venta que había quedado PAGADA por él
     * vuelve a PENDIENTE (su saldo ya no está cubierto).
     */
    public void volverAPendiente(Long ventaId) {
        Venta venta = obtenerPorId(ventaId);
        if (venta.getEstado() == Venta.EstadoVenta.ANULADA) {
            throw new ReglaNegocioException("La venta #" + ventaId + " está ANULADA: su dinero se resuelve en Devoluciones.");
        }
        venta.setEstadoPago(Venta.EstadoPago.PENDIENTE);
        ventaRepository.save(venta);
    }

    /**
     * Transición REGISTRADA -> ANULADA.
     *
     * Reglas de negocio:
     *  - Solo se anula una venta REGISTRADA (409 si ya está ANULADA): sin esta regla,
     *    anular dos veces devolvería el stock dos veces.
     *  - Efectos colaterales, en la misma transacción:
     *    1) se devuelve al inventario lo vendido de los productos con controlaStock() = true
     *       (los equipos no se almacenan, no se restauran);
     *    2) con VentaAnuladaEvent: Postventa cancela los mantenimientos aún pendientes, Facturación
     *       emite la nota de crédito y Cobranza deja pendiente la devolución de lo ya pagado.
     */
    public VentaResponseDTO anular(Long ventaId, String motivo, String usuario) {
        // Auditoría M4: como en Cobranza, la venta guarda quién la anuló y por qué (motivo obligatorio)
        String motivoLimpio = motivo == null ? "" : motivo.trim();
        if (motivoLimpio.length() < 5) {
            throw new IllegalArgumentException("Indique el motivo de la anulación (al menos 5 caracteres).");
        }
        if (motivoLimpio.length() > 300) {
            throw new IllegalArgumentException("El motivo de la anulación puede tener hasta 300 caracteres.");
        }
        // Fila bloqueada hasta el fin de la transacción (revisión externa): dos anulaciones simultáneas
        // de la misma venta devolverían el stock dos veces; la segunda espera y encuentra ANULADA (409).
        Venta venta = ventaRepository.bloquear(ventaId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Venta no encontrada: " + ventaId));
        if (venta.esImportada()) throw new ReglaNegocioException("Una venta importada se anula en su sistema de origen; no se devuelve stock ni se emiten notas aquí.");
        if (venta.getEstado() == Venta.EstadoVenta.ANULADA) {
            throw new ReglaNegocioException("La venta #" + ventaId + " ya está ANULADA.");
        }

        if (venta.getCreditoDevoluciones().signum() > 0) {
            throw new ReglaNegocioException("Esta venta tiene devoluciones parciales. Devuelva las cantidades restantes mediante notas de crédito; no se puede anular nuevamente el total.");
        }
        java.util.Map<Long, Integer> devueltas = new java.util.HashMap<>();
        for (DetalleVenta detalle : venta.getDetalles()) {
            devueltas.merge(detalle.getProducto().getId(), detalle.getCantidad(), Integer::sum);
        }
        productoService.sumarStock(devueltas);
        venta.setEstado(Venta.EstadoVenta.ANULADA);
        venta.setFechaAnulacion(LocalDate.now());
        venta.setAnuladoPor(usuario);
        venta.setMotivoAnulacion(motivoLimpio);

        Venta anulada = ventaRepository.save(venta);
        ComprobantesDeVenta facturacion = comprobantes.getIfAvailable();
        String documento = facturacion == null ? null : facturacion.numeroComprobanteDeVenta(ventaId).orElse(null);
        eventos.publishEvent(new VentaAnuladaEvent(ventaId, venta.getCliente().getId(), venta.getMoneda(),
                venta.getFechaAnulacion(), documento, motivoLimpio, venta.calcularTotal(),
                venta.getEstadoPago() == Venta.EstadoPago.PAGADO,
                venta.getTipoPago()==Venta.TipoPago.CONTADO ? venta.calcularNetoACobrar() : BigDecimal.ZERO));

        log.info("Venta {} anulada por {}: stock restaurado. Motivo: {}", ventaId, usuario, motivoLimpio);
        return respuesta(anulada);
    }

    /** Idempotente: cerrar no repite el hecho comercial ni emite otro documento. */
    public VentaResponseDTO cerrarDevolucionTotal(Long ventaId, String motivo, String usuario) {
        String limpio=motivo==null ? "" : motivo.trim();
        if(limpio.length()<5 || limpio.length()>300) throw new IllegalArgumentException("Indique el motivo del cierre (5 a 300 caracteres).");
        Venta venta=obtenerParaCobro(ventaId);
        if(venta.isDevueltaTotalmente()) return respuesta(venta);
        if(venta.getEstado()!=Venta.EstadoVenta.REGISTRADA || venta.getCreditoDevoluciones().signum()<=0
                || venta.getCreditoDevoluciones().compareTo(venta.calcularTotal())!=0)
            throw new ReglaNegocioException("Todavía quedan productos o importes por devolver. Registre la devolución restante antes de cerrar.");
        var facturacion=comprobantes.getIfAvailable();
        if(facturacion==null || !facturacion.devolucionTotalAcreditada(ventaId))
            throw new ReglaNegocioException("El cierre requiere que todas las notas de devolución estén aceptadas u observadas. Revise su estado antes de continuar.");
        venta.setEstado(Venta.EstadoVenta.ANULADA);
        venta.setDevueltaTotalmente(true);
        venta.setFechaAnulacion(LocalDate.now());venta.setAnuladoPor(usuario);venta.setMotivoAnulacion(limpio);
        eventos.publishEvent(new com.bomerp.ventas.venta.event.VentaDevueltaTotalEvent(ventaId,"Venta devuelta totalmente: "+limpio));
        return respuesta(ventaRepository.save(venta));
    }

    /** Fachada para Cobranza: ventas REGISTRADAS aún no pagadas (opcional: de un cliente). */
    @Transactional(readOnly = true)
    public List<Venta> listarPendientesDeCobro(Long clienteId) {
        return ventaRepository.pendientesIncluyendoConstancias()
                .stream()
                .filter(v -> clienteId == null || v.getCliente().getId().equals(clienteId))
                .toList();
    }

    /**
     * Fachada para Cobranza: la venta con su fila bloqueada hasta el fin de la transacción, para que
     * dos cobros simultáneos no superen juntos el saldo. 404 si no existe.
     */
    public Venta obtenerParaCobro(Long ventaId) {
        return ventaRepository.bloquear(ventaId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Venta no encontrada: " + ventaId));
    }

    /** La nota controla las cantidades; Ventas aplica el ajuste bajo el mismo bloqueo que Cobranza. */
    public void registrarDevolucionParcial(Long ventaId, java.math.BigDecimal monto,
                                           java.util.Map<Long, Integer> stock) {
        Venta venta = obtenerParaCobro(ventaId);
        if (venta.getEstado() != Venta.EstadoVenta.REGISTRADA || monto.signum() <= 0
                || monto.compareTo(venta.calcularTotalExigible()) > 0) {
            throw new ReglaNegocioException("La devolución supera el importe disponible de la venta.");
        }
        productoService.sumarStock(stock);
        venta.setCreditoDevoluciones(venta.getCreditoDevoluciones().add(monto));
        eventos.publishEvent(new com.bomerp.ventas.venta.event.DevolucionParcialEvent(
                ventaId, venta.getCliente().getId(), venta.getMoneda(), venta.calcularTotal(),
                venta.calcularTotalExigible(), venta.getTipoPago() == Venta.TipoPago.CONTADO,
                venta.getTipoPago()==Venta.TipoPago.CONTADO ? venta.calcularNetoACobrar() : BigDecimal.ZERO));
    }

    /** Fachada para otros módulos (Cobranza): 404 si la venta no existe. */
    @Transactional(readOnly = true)
    public Venta obtenerPorIdPublico(Long ventaId) {
        return obtenerPorId(ventaId);
    }

    public void vincularOrdenDeOrigen(Long ventaId, Long ordenId) {
        obtenerPorId(ventaId).setOrdenTrabajoOrigenId(ordenId);
    }

    @Transactional(readOnly = true)
    public List<Long> ventasAnuladasDeOrden(Long ordenId, Long ultimaVentaId) {
        return ventaRepository.idsAnuladosDeOrden(ordenId, ultimaVentaId);
    }

    /** Fachada para Facturación: guarda en la venta el comprobante que se le emitió. */
    public void asignarComprobante(Long ventaId, Long comprobanteId) {
        obtenerPorId(ventaId).setComprobanteId(comprobanteId);
    }

    /** Fachada para Reportes: ventas REGISTRADAS (no anuladas) entre dos fechas. */
    @Transactional(readOnly = true)
    public List<Venta> registradasEntre(LocalDate desde, LocalDate hasta) {
        return ventaRepository.findByEstadoAndFechaVentaBetween(Venta.EstadoVenta.REGISTRADA, desde, hasta);
    }

    /** Fachada para Reportes: ventas REGISTRADAS sin pagar cuya fecha límite ya pasó. */
    @Transactional(readOnly = true)
    public List<Venta> pendientesVencidasAl(LocalDate dia) {
        return ventaRepository.findByEstadoAndEstadoPagoAndFechaLimitePagoBefore(
                Venta.EstadoVenta.REGISTRADA, Venta.EstadoPago.PENDIENTE, dia);
    }

    /** Fachada para Rentabilidad: líneas de las ventas no anuladas del periodo (con venta, cliente y producto). */
    @Transactional(readOnly = true)
    public List<DetalleVenta> lineasVendidas(LocalDate desde, LocalDate hasta) {
        return ventaRepository.lineasVendidas(desde, hasta);
    }

    /** Fachada para Rentabilidad: líneas de unas ventas (las que facturaron órdenes de trabajo). */
    @Transactional(readOnly = true)
    public List<DetalleVenta> lineasDeVentas(java.util.Collection<Long> ids) {
        return ventaRepository.lineasDeVentas(ids);
    }

    private Venta obtenerPorId(Long ventaId) {
        return ventaRepository.findById(ventaId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Venta no encontrada: " + ventaId));
    }

    /** S/ o US$, para los mensajes y el historial. */
    static String simbolo(String moneda) {
        return "DOLARES".equals(moneda) ? "US$" : "S/";
    }

    /**
     * descuentoPorcentaje: opcional, % negociado de la línea (0 a tope del rol).
     * precioUnitario: opcional, precio editado en la moneda de la venta (null = el de catálogo); solo puede subir,
     * con motivoPrecio (5 a 200 caracteres) y el permiso "Editar precio en la venta" (auditoría M1).
     */
    public record ItemVentaDTO(
            @jakarta.validation.constraints.NotNull(message = "Cada línea necesita un producto.") Long productoId,
            @jakarta.validation.constraints.NotNull(message = "Cada línea necesita una cantidad.")
            @jakarta.validation.constraints.Positive(message = "La cantidad debe ser mayor que cero.") Integer cantidad,
            BigDecimal descuentoPorcentaje,
            @jakarta.validation.constraints.Positive(message = "El precio debe ser mayor que cero.") BigDecimal precioUnitario,
            String motivoPrecio) {

        /** Línea con el precio de catálogo. */
        public ItemVentaDTO(Long productoId, Integer cantidad, BigDecimal descuentoPorcentaje) {
            this(productoId, cantidad, descuentoPorcentaje, null, null);
        }
    }

    /** El contado cubre el neto de JD; la constancia se acredita por separado. */
    private void ajustarContadoConDeduccion(Venta venta) {
        if (venta.getTipoPago()==Venta.TipoPago.CONTADO && venta.getMontoDeduccion()!=null && venta.getMontoDeduccion().signum()>0)
            venta.setEstadoPago(Venta.EstadoPago.PENDIENTE);
    }

    /** Después de calcular tributos se ajusta el contado que tiene constancia pendiente. */
    private void aplicarFormaPago(Venta venta, Venta.TipoPago tipoPago, Integer diasCredito) {
        if (tipoPago == Venta.TipoPago.CREDITO) {
            int dias = diasCredito != null ? diasCredito : 30;
            if (dias < 1 || dias > 365) {
                throw new IllegalArgumentException("Los días de crédito deben estar entre 1 y 365.");
            }
            venta.setDiasCredito(dias);
            // El crédito corre desde la fecha de la venta (con fecha pasada, desde ese día)
            venta.setFechaLimitePago(venta.getFechaVenta().plusDays(dias));
        } else {
            venta.setEstadoPago(Venta.EstadoPago.PAGADO);
        }
    }
}
