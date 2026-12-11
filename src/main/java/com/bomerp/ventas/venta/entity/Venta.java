package com.bomerp.ventas.venta.entity;
import com.bomerp.ventas.detalleventa.entity.DetalleVenta;

import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.proformas.proforma.entity.Proforma;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Cabecera de una venta. Puede originarse de dos formas:
 *   1) A partir de una Proforma aceptada (RF: conversión sin doble digitación)
 *   2) De forma directa, sin pasar por proforma previa
 *
 * El detalle (productos vendidos) vive en DetalleVenta.
 */
@Entity
@Table(name = "VENTAS")
@Getter
@Setter
@NoArgsConstructor
public class Venta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "cliente_id", nullable = false)
    @NotNull
    private Cliente cliente;

    @Column(name="origen_importacion", length=5)
    private String origenImportacion;
    @Column(name="base_importada", precision=12, scale=2)
    private BigDecimal baseImportada;
    @Column(name="igv_importado", precision=12, scale=2)
    private BigDecimal igvImportado;
    @Column(name="total_importado", precision=12, scale=2)
    private BigDecimal totalImportado;
    public boolean esImportada() { return origenImportacion != null; }

    /** Nula si la venta se registró directamente, sin proforma previa */
    @ManyToOne
    @JoinColumn(name = "proforma_id")
    private Proforma proformaOrigen;

    /** Orden que originó la venta, incluso cuando la venta se anula y se vuelve a facturar. */
    @Column(name = "orden_trabajo_origen_id")
    private Long ordenTrabajoOrigenId;

    @Column(name = "fecha_venta", nullable = false)
    private LocalDate fechaVenta = LocalDate.now();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoPago tipoPago;

    /** Solo aplica si tipoPago = CREDITO (RNF: seguimiento de cobranza) */
    @Column(name = "dias_credito")
    private Integer diasCredito;

    @Column(name = "fecha_limite_pago")
    private LocalDate fechaLimitePago;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EstadoPago estadoPago = EstadoPago.PENDIENTE;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Moneda moneda;

    /**
     * Tipo de cambio usado en la venta (soles por dólar). Queda guardado para que la venta,
     * su factura y los reportes no cambien cuando el tipo de cambio sube o baja después.
     */
    @Column(name = "tipo_cambio", precision = 10, scale = 4)
    private BigDecimal tipoCambio;

    /**
     * Ciclo de vida de la venta (independiente del estado de cobro).
     * La columna se agregó con DEFAULT 'REGISTRADA' (las ventas que ya existían quedaron REGISTRADA);
     * ese DEFAULT sigue en Oracle. Las ventas nuevas toman REGISTRADA desde Java.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 20)
    private EstadoVenta estado = EstadoVenta.REGISTRADA;

    /** Fecha en que se anuló (null si está REGISTRADA). La usa el kardex para la devolución de stock. */
    @Column(name = "fecha_anulacion")
    private LocalDate fechaAnulacion;

    /** Usuario que la anuló y por qué (auditoría M4; migracion_venta_anulacion.sql). Null si está REGISTRADA. */
    @Column(name = "anulado_por", length = 100)
    private String anuladoPor;

    @Column(name = "motivo_anulacion", length = 300)
    private String motivoAnulacion;

    @OneToMany(mappedBy = "venta", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<DetalleVenta> detalles = new ArrayList<>();

    /**
     * Quién registró la venta: el "sub" del JWT de Keycloak (UUID), nunca un dato que envíe el cliente.
     * Nulo en las ventas anteriores a S10 (no se reescribe el pasado).
     */
    @Column(name = "vendedor_id", length = 36)
    private String vendedorId;

    /** preferred_username del mismo token (lisandro, lucy), para mostrarlo sin consultar Keycloak. */
    @Column(name = "vendedor_nombre", length = 60)
    private String vendedorNombre;

    /**
     * Detracción (SPOT) o retención del IGV que corresponde a la venta, calculada al registrarla
     * (ver DeduccionTributariaService). Ese monto no lo paga el cliente a JD: lo deposita en la cuenta
     * de detracciones del Banco de la Nación o lo retiene y entrega el comprobante de retención.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_deduccion", nullable = false, length = 12)
    private TipoDeduccion tipoDeduccion = TipoDeduccion.NINGUNA;

    @Column(name = "porcentaje_deduccion", precision = 5, scale = 2)
    private BigDecimal porcentajeDeduccion;

    /** Código SUNAT guardado al registrar la operación; no depende de cambios posteriores del catálogo. */
    @Column(name = "codigo_detraccion", length = 3)
    private String codigoDetraccion;

    /** Importe en la moneda de la venta; previsión para la retención. */
    @Column(name = "monto_deduccion", precision = 12, scale = 2)
    private BigDecimal montoDeduccion;

    /** Importe SPOT en soles guardado al registrar; la cobranza sigue en la moneda de la venta. */
    @Column(name = "monto_detraccion_soles", precision = 12, scale = 2)
    private BigDecimal montoDetraccionSoles;

    public BigDecimal detraccionEnSoles() {
        if (tipoDeduccion != TipoDeduccion.DETRACCION || montoDeduccion == null) return BigDecimal.ZERO;
        if (montoDetraccionSoles != null) return montoDetraccionSoles;
        if (moneda == Moneda.SOLES) return montoDeduccion;
        if (tipoCambio == null || tipoCambio.signum() <= 0) {
            throw new com.bomerp.config.ReglaNegocioException("Falta tipo de cambio para expresar la detraccion en soles.");
        }
        return montoDeduccion.multiply(tipoCambio).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /** Referencia al comprobante generado (se conecta con el módulo Facturación) */
    @Column(name = "comprobante_id")
    private Long comprobanteId;

    /** Canal elegido para la emisión. PORTAL reserva la venta y bloquea la emisión desde SGE-JD. */
    @Column(name="canal_emision", length=10)
    private String canalEmision;

    @ElementCollection
    @CollectionTable(name="CUOTAS_VENTA", joinColumns=@JoinColumn(name="venta_id"))
    @OrderColumn(name="numero")
    private java.util.List<CuotaCredito> cuotas = new java.util.ArrayList<>();

    /** Ventas antiguas mantienen su vencimiento único. */
    public java.util.List<CuotaCredito> cuotasPactadas() {
        if (tipoPago != TipoPago.CREDITO) return java.util.List.of();
        return cuotas.isEmpty() ? java.util.List.of(new CuotaCredito(fechaLimitePago,calcularNetoACobrar())) : java.util.List.copyOf(cuotas);
    }
    public void pactarCuotas(java.util.List<CuotaCredito> plan) {
        if (plan == null || plan.isEmpty()) return;
        if (tipoPago != TipoPago.CREDITO) throw new IllegalArgumentException("Las cuotas requieren pago a crédito.");
        if (plan.size()>36) throw new IllegalArgumentException("Se admiten hasta 36 cuotas.");
        LocalDate anterior = fechaVenta.isAfter(LocalDate.now()) ? fechaVenta : LocalDate.now();
        BigDecimal suma=BigDecimal.ZERO;
        for (var c : plan) {
            if (c==null || c.getVencimiento()==null || !c.getVencimiento().isAfter(anterior))
                throw new IllegalArgumentException("Las cuotas deben tener fechas futuras en orden creciente.");
            if (c.getMonto()==null || c.getMonto().signum()<=0 || c.getMonto().scale()>2)
                throw new IllegalArgumentException("Cada cuota debe tener importe positivo con hasta dos decimales.");
            suma=suma.add(c.getMonto()); anterior=c.getVencimiento();
        }
        if (suma.compareTo(calcularNetoACobrar())!=0) throw new IllegalArgumentException("Las cuotas deben sumar el monto neto del crédito: "+calcularNetoACobrar());
        cuotas.clear();cuotas.addAll(plan);
        fechaLimitePago=anterior;
        diasCredito=Math.toIntExact(java.time.temporal.ChronoUnit.DAYS.between(fechaVenta,anterior));
    }

    public record CuotaSaldo(int numero, LocalDate vencimiento, BigDecimal monto, BigDecimal ajuste,
                             BigDecimal pagado, BigDecimal pendiente, String estado) {}
    public java.util.List<CuotaSaldo> saldoCuotas(BigDecimal pagadoDirecto, LocalDate hoy) {
        var plan=cuotasPactadas();
        BigDecimal[] ajustes=new BigDecimal[plan.size()];
        BigDecimal credito=getCreditoDevoluciones();
        for(int i=plan.size()-1;i>=0;i--) { ajustes[i]=credito.min(plan.get(i).getMonto());credito=credito.subtract(ajustes[i]); }
        var resultado=new java.util.ArrayList<CuotaSaldo>();
        BigDecimal disponible=pagadoDirecto.max(BigDecimal.ZERO);
        for(int i=0;i<plan.size();i++) {
            var c=plan.get(i);BigDecimal exigible=c.getMonto().subtract(ajustes[i]);
            BigDecimal abonado=disponible.min(exigible);disponible=disponible.subtract(abonado);
            BigDecimal pendiente=exigible.subtract(abonado);
            String estado=pendiente.signum()==0 ? "PAGADA" : c.getVencimiento().isBefore(hoy) ? "VENCIDA" : "PENDIENTE";
            resultado.add(new CuotaSaldo(i+1,c.getVencimiento(),c.getMonto(),ajustes[i],abonado,pendiente,estado));
        }
        return resultado;
    }

    /** Cierre comercial usando las notas previas; ANULADA impide nuevas operaciones. */
    @Column(name="devuelta_totalmente")
    private Boolean devueltaTotalmente = false;
    public boolean isDevueltaTotalmente() { return Boolean.TRUE.equals(devueltaTotalmente); }

    /** Importe comercial del reporte; el documento original nunca se reescribe. */
    public BigDecimal calcularImporteVigente() {
        return estado==EstadoVenta.REGISTRADA ? calcularTotalExigible() : BigDecimal.ZERO.setScale(2);
    }

    public String descripcionEstadoComercial() {
        return isDevueltaTotalmente() ? "DEVUELTA TOTALMENTE" : estado.name();
    }
    public String descripcionCobro() {
        if(getCreditoDevoluciones().signum()>0 && calcularTotalExigible().signum()==0) return "SIN SALDO: COMPENSADO POR DEVOLUCIÓN";
        if(getCreditoDevoluciones().signum()>0 && estadoPago==EstadoPago.PAGADO) return "SALDO CUBIERTO (INCLUYE DEVOLUCIÓN)";
        return estadoPago.name();
    }

    public enum TipoPago {
        CONTADO, CREDITO
    }

    public enum EstadoPago {
        PENDIENTE, PAGADO, ATRASADO
    }

    public enum Moneda {
        SOLES, DOLARES
    }

    public enum EstadoVenta {
        REGISTRADA, ANULADA
    }

    public enum TipoDeduccion {
        NINGUNA, DETRACCION, RETENCION
    }

    /** Lo que el cliente le paga directamente a JD: total menos la detracción o retención. */
    public BigDecimal calcularNetoACobrar() {
        BigDecimal deduccion = montoDeduccion != null ? montoDeduccion : BigDecimal.ZERO;
        return calcularTotal().subtract(deduccion);
    }

    @Column(name = "credito_devoluciones", precision = 12, scale = 2)
    private BigDecimal creditoDevoluciones = BigDecimal.ZERO;

    public BigDecimal getCreditoDevoluciones() {
        return creditoDevoluciones == null ? BigDecimal.ZERO : creditoDevoluciones;
    }

    /** Importe comercial vigente; el total del comprobante original se conserva. */
    public BigDecimal calcularTotalExigible() {
        return calcularTotal().subtract(getCreditoDevoluciones()).max(BigDecimal.ZERO);
    }

    public BigDecimal calcularSubtotal() {
        if (esImportada() && baseImportada != null) return baseImportada;
        return detalles.stream()
                .map(DetalleVenta::calcularSubtotalDetalle)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private static final BigDecimal IGV = new BigDecimal("0.18");

    public BigDecimal calcularIgv() {
        if (esImportada() && igvImportado != null) return igvImportado;
        return calcularIgv(calcularSubtotal());
    }

    public static BigDecimal calcularIgv(BigDecimal subtotal) {
        return subtotal.multiply(IGV).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    public BigDecimal calcularTotal() {
        if (esImportada() && totalImportado != null) return totalImportado;
        return calcularSubtotal().add(calcularIgv()).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /**
     * Agrega la línea y le guarda el costo del producto de hoy (el de su última compra sin IGV, o el costo base si
     * nunca se compró; auditoría M1), llevado a la moneda de la venta.
     */
    public void agregarDetalle(DetalleVenta detalle) {
        detalles.add(detalle);
        detalle.setVenta(this);
        if (detalle.getCostoUnitario() == null && detalle.getProducto() != null && detalle.getProducto().costoVigente() != null
                && moneda != null) {
            String monedaProducto = detalle.getProducto().getMoneda().name();
            if (monedaProducto.equals(moneda.name()) || tipoCambio != null) {
                detalle.setCostoUnitario(com.bomerp.config.tipocambio.TipoCambioService.convertir(
                        detalle.getProducto().costoVigente(), monedaProducto, moneda.name(), tipoCambio)
                        .setScale(2, java.math.RoundingMode.HALF_UP));
            }
        }
    }
}
