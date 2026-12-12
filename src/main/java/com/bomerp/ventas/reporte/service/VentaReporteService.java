package com.bomerp.ventas.reporte.service;

import com.bomerp.clientes.cliente.service.ClienteService;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.config.exportacion.ExcelBuilder;
import com.bomerp.ventas.venta.service.ComprobantesDeVenta;
import com.bomerp.ventas.detalleventa.entity.DetalleVenta;
import com.bomerp.ventas.venta.dto.VentaResponseDTO;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.venta.service.VentaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * Reportes del módulo Ventas: exportación a Excel e historial por cliente.
 * Cada módulo expone sus propias consultas (decisión del equipo); este servicio solo
 * usa fachadas públicas: VentaService, ClienteService y FacturacionService.
 */
@Service
@Transactional(readOnly = true)
public class VentaReporteService {

    private final VentaService ventaService;
    private final ClienteService clienteService;
    private final ComprobantesDeVenta facturacionService;

    public VentaReporteService(VentaService ventaService, ClienteService clienteService,
                               ComprobantesDeVenta facturacionService) {
        this.ventaService = ventaService;
        this.clienteService = clienteService;
        this.facturacionService = facturacionService;
    }

    /**
     * Excel con los mismos filtros del reporte de la SPA. Resumen, más dos hojas:
     * "Ventas" (una fila por venta) y "Detalle" (una fila por producto vendido).
     */
    public byte[] exportarExcel(Venta.EstadoVenta estado, LocalDate desde, LocalDate hasta, Long clienteId) {
        return exportarExcel(estado, desde, hasta, clienteId, com.bomerp.config.datos.FiltroDatos.TODOS);
    }

    public byte[] exportarExcel(Venta.EstadoVenta estado, LocalDate desde, LocalDate hasta, Long clienteId,
            com.bomerp.config.datos.FiltroDatos datos) {
        List<Venta> ventas = ventaService.buscar(estado, desde, hasta, clienteId).stream()
                .filter(v -> datos.incluye(v.getCliente().getNombreORazonSocial())).toList();
        String filtros = ExcelBuilder.describirPeriodo(desde, hasta)
                + (estado != null ? " · estado " + estado : "")
                + (clienteId != null ? " · cliente " + clienteService.obtenerPorId(clienteId).getNombreORazonSocial() : "");

        ExcelBuilder excel = new ExcelBuilder();
        var resumen=excel.hoja("Resumen", "Resumen de ventas", filtros,
                ExcelBuilder.texto("Concepto"),ExcelBuilder.texto("Moneda"),ExcelBuilder.moneda("Importe / cantidad")).resumen();
        for(var moneda:Venta.Moneda.values()) {
            var todas=ventas.stream().filter(v->v.getMoneda()==moneda).toList();
            if(todas.isEmpty()) continue;
            var vigentes=todas.stream().filter(v->v.getEstado()==Venta.EstadoVenta.REGISTRADA).toList();
            resumen.seccion("Ventas · "+moneda);
            resumen.fila("Ventas registradas",moneda,todas.size());
            resumen.fila("Ventas vigentes",moneda,vigentes.size());
            resumen.fila("Subtotal original de ventas vigentes",moneda,sumar(vigentes,Venta::calcularSubtotal));
            resumen.fila("IGV original de ventas vigentes",moneda,sumar(vigentes,Venta::calcularIgv));
            resumen.fila("Total original de ventas vigentes",moneda,sumar(vigentes,Venta::calcularTotal));
            resumen.fila("Devoluciones de ventas vigentes",moneda,sumar(vigentes,Venta::getCreditoDevoluciones));
            resumen.destacar("Importe vigente",moneda,sumar(vigentes,Venta::calcularImporteVigente));
        }
        resumen.nota("Los importes vigentes excluyen ventas anuladas y descuentan devoluciones. Las hojas Ventas y Detalle conservan todos los registros del filtro, sin sumar monedas distintas.");
        ExcelBuilder.Hoja hojaVentas = excel.hoja("Ventas", "Reporte de ventas", filtros,
                ExcelBuilder.entero("N° venta"), ExcelBuilder.fecha("Fecha"), ExcelBuilder.texto("Cliente"),
                ExcelBuilder.texto("RUC / DNI"), ExcelBuilder.texto("Tipo de pago"), ExcelBuilder.entero("Días de crédito"),
                ExcelBuilder.fecha("Fecha límite de pago"), ExcelBuilder.texto("Estado"), ExcelBuilder.fecha("Fecha de anulación"),
                ExcelBuilder.texto("Estado de pago"), ExcelBuilder.texto("Origen"), ExcelBuilder.texto("Comprobante"),
                ExcelBuilder.texto("Nota de crédito"), ExcelBuilder.texto("Moneda"), ExcelBuilder.tipoCambio("Tipo de cambio"),
                ExcelBuilder.moneda("Subtotal original"),
                ExcelBuilder.moneda("IGV original"), ExcelBuilder.moneda("Total original"),
                ExcelBuilder.moneda("Devoluciones con IGV"), ExcelBuilder.moneda("Importe vigente"));
        ExcelBuilder.Hoja hojaDetalle = excel.hoja("Detalle", "Detalle de productos vendidos", filtros,
                ExcelBuilder.entero("N° venta"), ExcelBuilder.fecha("Fecha"), ExcelBuilder.texto("Cliente"),
                ExcelBuilder.texto("Estado"), ExcelBuilder.texto("Producto"), ExcelBuilder.texto("Categoría"),
                ExcelBuilder.texto("Tipo / área"), ExcelBuilder.entero("Cantidad"), ExcelBuilder.moneda("Precio unitario"),
                ExcelBuilder.moneda("Descuento %"), ExcelBuilder.moneda("Subtotal original"), ExcelBuilder.texto("Moneda"),
                ExcelBuilder.entero("Cantidad devuelta"),ExcelBuilder.entero("Cantidad conservada"),ExcelBuilder.moneda("Subtotal vigente sin IGV"));

        var devoluciones=facturacionService.devolucionesDeVentas(ventas.stream().map(Venta::getId).toList());
        for (Venta v : ventas) {
            var detalleReporte=VentaResponseDTO.desdeEntidad(v,devoluciones,null);
            int indiceDetalle=0;
            hojaVentas.fila(v.getId(), v.getFechaVenta(), v.getCliente().getNombreORazonSocial(), documento(v.getCliente()),
                    v.getTipoPago(), v.getDiasCredito(), v.getFechaLimitePago(), v.descripcionEstadoComercial(), v.getFechaAnulacion(),
                    v.descripcionCobro(), v.getProformaOrigen() != null ? "Cotización #" + v.getProformaOrigen().getId() : "Directa",
                    facturacionService.numeroComprobanteDeVenta(v.getId()).orElse(null),
                    facturacionService.numeroNotaCreditoDeVenta(v.getId()).orElse(null),
                    v.getMoneda(), v.getTipoCambio(), v.calcularSubtotal(), v.calcularIgv(), v.calcularTotal(),
                    v.getCreditoDevoluciones(),v.calcularImporteVigente());
            for (DetalleVenta d : v.getDetalles()) {
                var reporteLinea=detalleReporte.detalles().get(indiceDetalle++);
                hojaDetalle.fila(v.getId(), v.getFechaVenta(), v.getCliente().getNombreORazonSocial(), v.descripcionEstadoComercial(),
                        d.getProducto().getNombre(),
                        d.getProducto().getCategoria() != null ? d.getProducto().getCategoria().getNombre() : null,
                        d.getProducto().descripcionTipoArea(), d.getCantidad(), d.getPrecioUnitario(),
                        d.getDescuentoPorcentaje(), d.calcularSubtotalDetalle(), v.getMoneda(),
                        reporteLinea.cantidadDevuelta(),reporteLinea.cantidadVigente(),reporteLinea.subtotalVigente());
            }
        }

        // Totales vigentes por moneda (las ANULADAS no cuentan como ingreso)
        for (Venta.Moneda moneda : Venta.Moneda.values()) {
            List<Venta> vigentes = ventas.stream()
                    .filter(v -> v.getEstado() == Venta.EstadoVenta.REGISTRADA && v.getMoneda() == moneda).toList();
            if (!vigentes.isEmpty()) {
                hojaVentas.filaTotal("Totales: original / devoluciones / vigente (" + vigentes.size() + " ventas)", null, null, null, null,
                        null, null, null, null, null, null, null, null, moneda, null,
                        sumar(vigentes, Venta::calcularSubtotal), sumar(vigentes, Venta::calcularIgv), sumar(vigentes, Venta::calcularTotal),
                        sumar(vigentes,Venta::getCreditoDevoluciones),sumar(vigentes,Venta::calcularImporteVigente));
            }
        }
        return excel.generar();
    }

    /** Historial de un cliente: todas sus ventas, totales por moneda y lo que tiene pendiente de pago. */
    public HistorialCliente historialCliente(Long clienteId) {
        Cliente cliente = clienteService.obtenerPorId(clienteId);
        List<Venta> ventas = ventaService.buscar(null, null, null, clienteId);
        List<Venta> vigentes = ventas.stream().filter(v -> v.getEstado() == Venta.EstadoVenta.REGISTRADA).toList();
        Predicate<Venta> pendiente = v -> v.getEstadoPago() != Venta.EstadoPago.PAGADO;

        return new HistorialCliente(
                cliente.getId(), cliente.getNombreORazonSocial(), documento(cliente), cliente.getTipo().name(),
                vigentes.size(), ventas.size() - vigentes.size(),
                sumar(filtrar(vigentes, Venta.Moneda.SOLES), Venta::calcularImporteVigente),
                sumar(filtrar(vigentes, Venta.Moneda.DOLARES), Venta::calcularImporteVigente),
                sumar(filtrar(vigentes, Venta.Moneda.SOLES).stream().filter(pendiente).toList(), Venta::calcularTotal),
                sumar(filtrar(vigentes, Venta.Moneda.DOLARES).stream().filter(pendiente).toList(), Venta::calcularTotal),
                vigentes.stream().map(Venta::getFechaVenta).min(Comparator.naturalOrder()).orElse(null),
                vigentes.stream().map(Venta::getFechaVenta).max(Comparator.naturalOrder()).orElse(null),
                ventaService.listar(null,null,null,clienteId));
    }

    public record HistorialCliente(
            Long clienteId, String nombre, String documento, String tipo,
            int cantidadVentas, int cantidadAnuladas,
            BigDecimal totalSoles, BigDecimal totalDolares,
            BigDecimal pendienteSoles, BigDecimal pendienteDolares,
            LocalDate primeraCompra, LocalDate ultimaCompra,
            List<VentaResponseDTO> ventas) {}

    private static String documento(Cliente c) {
        return c.getRuc() != null ? c.getRuc() : c.getDni();
    }

    private static List<Venta> filtrar(List<Venta> ventas, Venta.Moneda moneda) {
        return ventas.stream().filter(v -> v.getMoneda() == moneda).toList();
    }

    private static BigDecimal sumar(List<Venta> ventas, java.util.function.Function<Venta, BigDecimal> campo) {
        return ventas.stream().map(campo).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
