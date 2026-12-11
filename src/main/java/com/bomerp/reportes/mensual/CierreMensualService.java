package com.bomerp.reportes.mensual;

import com.bomerp.compras.compra.service.CompraService;
import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.facturacion.facturacion.service.FacturacionService;

import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.venta.service.VentaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.*;
import java.time.*;
import java.util.*;

/** Resumen de control: separa operación comercial y documentos con validez acreditada. */
@Service
public class CierreMensualService {
    private final VentaService ventas;
    private final CompraService compras;
    private final FacturacionService facturacion;
    private final RevisionMensualService revision;
    private final com.bomerp.cobranza.resumen.ResumenEconomicoService economia;
    public CierreMensualService(VentaService ventas, CompraService compras, FacturacionService facturacion) {
        this(ventas,compras,facturacion,null);
    }
    public CierreMensualService(VentaService ventas,CompraService compras,FacturacionService facturacion,RevisionMensualService revision) {
        this(ventas,compras,facturacion,revision,null);
    }
    @org.springframework.beans.factory.annotation.Autowired
    public CierreMensualService(VentaService ventas,CompraService compras,FacturacionService facturacion,RevisionMensualService revision,
            com.bomerp.cobranza.resumen.ResumenEconomicoService economia) {
        this.ventas=ventas;this.compras=compras;this.facturacion=facturacion;this.revision=revision;this.economia=economia;
    }
    public record Fila(String tipo, Long id, LocalDate fecha, String numero, String tercero, String moneda,
                       String estado, String ambiente, BigDecimal base, BigDecimal igv, BigDecimal total, boolean incluido, List<Linea> detalles) {
        public Fila(String tipo, Long id, LocalDate fecha, String numero, String tercero, String moneda,
                    String estado, String ambiente, BigDecimal base, BigDecimal igv, BigDecimal total, boolean incluido) {
            this(tipo,id,fecha,numero,tercero,moneda,estado,ambiente,base,igv,total,incluido,List.of());
        }
        public String clave() { return tipo + ":" + id; }
    }
    public record Linea(String clave, String descripcion, String tipoProducto, int cantidad,
                        BigDecimal base, BigDecimal igv, BigDecimal total) {}
    private record Detalle(Long id, String descripcion, String tipo, int cantidad, BigDecimal peso) {}
    public record Resumen(String moneda, BigDecimal ventasVigentes, BigDecimal compras, BigDecimal igvVentasVigentes,
                          BigDecimal igvComprasRegistradas, BigDecimal documentosValidos, BigDecimal notasValidas,
                          BigDecimal igvDocumentosNeto, BigDecimal diferenciaIgvReferencial, BigDecimal diferenciaIgvOperativa) {}
    public record Reporte(String periodo, List<Resumen> resumen, List<Fila> movimientos, List<String> observaciones,
                          BigDecimal tasaRentaPorcentaje, List<CuadrosMensuales.Cuadro> cuadros,CierreFiscal.Resumen fiscal,CobranzaMensual.Resumen cobranza) {
        public Reporte(String periodo,List<Resumen> resumen,List<Fila> movimientos,List<String> observaciones,
                BigDecimal tasa,List<CuadrosMensuales.Cuadro> cuadros,CierreFiscal.Resumen fiscal){this(periodo,resumen,movimientos,observaciones,tasa,cuadros,fiscal,null);}
        public Reporte(String periodo,List<Resumen> resumen,List<Fila> movimientos,List<String> observaciones,
                BigDecimal tasa,List<CuadrosMensuales.Cuadro> cuadros){this(periodo,resumen,movimientos,observaciones,tasa,cuadros,null);}
    }
    @Transactional(readOnly = true)
    public Reporte obtener(int anio, int mes) {
        return obtener(anio,mes,CuadrosMensuales.TASA_MODELO);
    }
    @Transactional(readOnly = true)
    public Reporte obtener(int anio, int mes, BigDecimal tasaRenta) {
        var tasa=CuadrosMensuales.validarTasa(tasaRenta);
        if(anio<2000 || anio>2100 || mes<1 || mes>12) throw new IllegalArgumentException("Indique un mes y año válidos (2000 a 2100).");
        YearMonth p=YearMonth.of(anio,mes); var desde=p.atDay(1); var hasta=p.atEndOfMonth();
        List<Fila> filas=new ArrayList<>();
        var revisiones=revision==null?Map.<String,RevisionDocumentoMensual>of():revision.revisiones();
        var comprasMapa=new LinkedHashMap<Long,com.bomerp.compras.compra.entity.Compra>();
        compras.buscar(desde,hasta,null).forEach(c->comprasMapa.put(c.getId(),c));
        for(var rev:revisiones.values()) if(rev.getClave().startsWith("COMPRA:")&&rev.getPeriodo().equals(p.toString())) {
            long id=Long.parseLong(rev.getClave().substring(7));
            compras.buscarPorId(id).ifPresent(c->comprasMapa.put(id,c));
        }
        var comprasPeriodo=comprasMapa.values().stream().filter(c->!revisiones.containsKey("COMPRA:"+c.getId())
            || revisiones.get("COMPRA:"+c.getId()).getPeriodo().equals(p.toString())).toList();
        var documentos=facturacion.comprobantesEntre(desde,hasta);
        var notasMapa=new LinkedHashMap<Long,com.bomerp.facturacion.notacredito.entity.NotaCredito>();
        facturacion.notasEntre(desde,hasta).forEach(n->notasMapa.put(n.getId(),n));
        var idsNotas=revisiones.values().stream().filter(r->r.getClave().startsWith("NOTA_CREDITO:")&&r.getPeriodo().equals(p.toString()))
            .map(r->Long.parseLong(r.getClave().substring(13))).toList();
        if(!idsNotas.isEmpty())facturacion.notasPorIds(idsNotas).forEach(n->notasMapa.put(n.getId(),n));
        var notas=notasMapa.values().stream().filter(n->!revisiones.containsKey("NOTA_CREDITO:"+n.getId())
            || revisiones.get("NOTA_CREDITO:"+n.getId()).getPeriodo().equals(p.toString())).toList();
        var operaciones=ventas.buscar(null,desde,hasta,null);
        var devoluciones=facturacion.devolucionesDeVentas(operaciones.stream().map(Venta::getId).toList());
        for(var v:operaciones) {
            BigDecimal baseDevuelta=v.getDetalles().stream().map(d->d.getId()==null ? null : devoluciones.get(d.getId()))
                    .filter(Objects::nonNull).map(x->x.base()).reduce(BigDecimal.ZERO,BigDecimal::add);
            boolean vigente=v.getEstado()==Venta.EstadoVenta.REGISTRADA;
            BigDecimal base=vigente ? v.calcularSubtotal().subtract(baseDevuelta).max(BigDecimal.ZERO) : BigDecimal.ZERO;
            BigDecimal total=v.calcularImporteVigente();
            filas.add(new Fila("VENTA",v.getId(),v.getFechaVenta(),"Venta #"+v.getId(),
                    v.getCliente().getNombreORazonSocial(),v.getMoneda().name(),v.descripcionEstadoComercial(),null,
                    base,total.subtract(base),total,vigente));
        }
        for(var c:comprasPeriodo) filas.add(new Fila("COMPRA",c.getId(),c.getFechaCompra(),c.getNumeroFactura(),
                c.getProveedor().getNombreORazonSocial(),c.getMoneda().name(),c.getEstadoPago().name(),null,
                c.getSubtotal()!=null?c.getSubtotal():com.bomerp.compras.compra.entity.Compra.sinIgv(c.getTotal()),
                c.getIgv()!=null?c.getIgv():c.getTotal().subtract(com.bomerp.compras.compra.entity.Compra.sinIgv(c.getTotal())),c.getTotal(),true));
        for(var c:documentos) filas.add(new Fila("COMPROBANTE",c.getId(),c.getFechaEmision(),
                c.getSerie()+"-"+c.getNumero(),c.getReceptorNombre(),c.getVenta().getMoneda().name(),c.estadoParaMostrar(),
                c.getAmbienteEmision()==null?"NO_REGISTRADO":c.getAmbienteEmision().name(),c.getVenta().calcularSubtotal(),c.getVenta().calcularIgv(),c.getTotal(),
                c.getEstadoSunat().valido() && c.getAmbienteEmision()==Comprobante.AmbienteEmision.PRODUCCION && !c.isReemplazado()));
        for(var n:notas) {
            var c=n.getComprobanteReferencia(); var v=c.getVenta();
            filas.add(new Fila("NOTA_CREDITO",n.getId(),n.getFechaEmision(),n.getSerie()+"-"+n.getNumero()+" → "+n.getNumeroComprobanteReferencia(),
                    c.getReceptorNombre(),v.getMoneda().name(),n.getEstadoSunat().name(),
                    n.getAmbienteEmision()==null?"NO_REGISTRADO":n.getAmbienteEmision().name(),n.calcularBase().negate(),n.calcularIgv().negate(),n.getTotal().negate(),
                    n.getEstadoSunat().valido() && n.getAmbienteEmision()==Comprobante.AmbienteEmision.PRODUCCION));
        }
        Map<String,List<Detalle>> detalles=new HashMap<>();
        for(var v:operaciones) detalles.put("VENTA:"+v.getId(),detalleVenta(v,devoluciones,true));
        for(var c:documentos) detalles.put("COMPROBANTE:"+c.getId(),detalleVenta(c.getVenta(),Map.of(),false));
        for(var c:comprasPeriodo) detalles.put("COMPRA:"+c.getId(),c.getDetalles().stream()
                .map(d->new Detalle(d.getId(),d.getProducto().getNombre(),tipoProducto(d.getProducto()),d.getCantidad(),
                        d.getPrecioUnitarioCompra().multiply(BigDecimal.valueOf(d.getCantidad())))).toList());
        for(var n:notas) detalles.put("NOTA_CREDITO:"+n.getId(),n.parcial()
                ? n.getLineas().stream().map(d->new Detalle(d.getDetalleVentaId(),d.getDescripcion(),"DEVOLUCION",d.getCantidad(),d.getBase())).toList()
                : detalleVenta(n.getComprobanteReferencia().getVenta(),Map.of(),false));
        filas=filas.stream().map(f->conDetalle(f,detalles.getOrDefault(f.clave(),List.of())))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        List<Resumen> resumen=resumir(filas);
        filas.sort(Comparator.comparing(Fila::fecha).thenComparing(Fila::tipo).thenComparing(Fila::id));
        var saldos=revision==null?new RevisionMensualService.Saldo(p.toString(),BigDecimal.ZERO,BigDecimal.ZERO,"",null,null):revision.saldo(p.toString());
        var fiscal=revision==null?null:CierreFiscal.calcular(filas,CierreFiscal.documentos(filas,revisiones),saldos,tasa);
        var cobranza=economia==null?null:CobranzaMensual.calcular(operaciones.stream().map(v->
                new CobranzaMensual.Linea(v.getId(),v.getFechaVenta(),v.getCliente().getNombreORazonSocial(),economia.deVenta(v.getId()))).toList());
        return new Reporte(p.toString(),resumen,filas,List.of(
                "Control mensual preliminar: no bloquea periodos ni presenta declaraciones a SUNAT.",
                "Ventas operativas: ventas del periodo por fecha de venta, con importes vigentes tras las devoluciones registradas al consultar; excluye anuladas o cerradas por devolución total.",
                "El importe operativo puede actualizarse por una devolución posterior al mes consultado. Los comprobantes conservan sus importes originales y las notas se muestran por su propia fecha de emisión.",
                "Bloque fiscal: solo comprobantes y notas aceptados/observados en PRODUCCION. Se calcula original menos notas del periodo; este neto es independiente del operativo y no vuelve a descontarse de él.",
                "El cálculo fiscal usa solo el crédito de compras marcado VALIDADO. Pendientes y NO_APLICA se muestran por separado. Los saldos anteriores de IGV y renta se aplican únicamente a su tributo y periodo.",
                "Monedas separadas: los cuadros en soles no consolidan operaciones en dólares. Se requiere validar el tipo de cambio de cada documento para la conversión fiscal.",
                "El resumen comercial usa ventas operativas y compras registradas; puede incluir pruebas. La estimación fiscal usa exclusivamente documentos válidos en producción y crédito validado.",
                "La tasa inicial de renta es 1 %. Verifique el régimen y la tasa aplicable con el contador; el límite de 300 UIT del RMT es anual, no mensual.",
                "Renta estimada: ingresos netos documentales por la tasa consultada, redondeada a soles, menos el saldo anterior de renta. Los saldos de IGV no se compensan contra la renta.",
                "Los periodos contables revisados no cambian fechas de emisión, stock ni pagos. Las notas se asignan a un único periodo y no se restan nuevamente de las ventas operativas.",
                "Facturas, notas o ambientes pendientes, rechazados, BETA, SIMULADO o no registrados se muestran, pero no se incluyen como documentos válidos.",
                "Cobranza: estado actual de las ventas del periodo, incluidos cobros posteriores al mes consultado. No es un flujo de caja del mes ni una foto histórica. Las constancias no son dinero recibido directamente por JD. Los pendientes continúan en Cobranza."),tasa,CuadrosMensuales.calcular(resumen,tasa),fiscal,cobranza);
    }
    private static String tipoProducto(com.bomerp.catalogo.producto.entity.Producto producto) {
        return producto.getTipoProducto()==null?"SIN_CLASIFICAR":producto.getTipoProducto().name();
    }
    private static List<Detalle> detalleVenta(Venta v, Map<Long,com.bomerp.ventas.venta.service.ComprobantesDeVenta.DevolucionLinea> devueltas, boolean vigente) {
        return v.getDetalles().stream().map(d -> {
            var dev=d.getId()==null?null:devueltas.get(d.getId());
            int cantidad=dev==null ? d.getCantidad() : Math.max(0,d.getCantidad()-dev.cantidad());
            BigDecimal base=d.calcularSubtotalDetalle().subtract(dev==null?BigDecimal.ZERO:dev.base()).max(BigDecimal.ZERO);
            if(vigente && v.getEstado()!=Venta.EstadoVenta.REGISTRADA) {cantidad=0; base=BigDecimal.ZERO;}
            return new Detalle(d.getId(),d.getDescripcion(),tipoProducto(d.getProducto()),cantidad,base);
        }).toList();
    }
    /** Distribuye los céntimos residuales en la última línea para conservar los totales del movimiento. */
    private static Fila conDetalle(Fila f,List<Detalle> datos) {
        BigDecimal peso=datos.stream().map(Detalle::peso).reduce(BigDecimal.ZERO,BigDecimal::add);
        BigDecimal baseUsada=BigDecimal.ZERO, igvUsado=BigDecimal.ZERO, pesoAcumulado=BigDecimal.ZERO;
        List<Linea> lineas=new ArrayList<>();
        for(int i=0;i<datos.size();i++) {
            var d=datos.get(i); boolean ultima=i==datos.size()-1;
            pesoAcumulado=pesoAcumulado.add(d.peso());
            BigDecimal base=ultima ? f.base().subtract(baseUsada) : peso.signum()==0 ? BigDecimal.ZERO
                    : f.base().multiply(pesoAcumulado).divide(peso,2,RoundingMode.HALF_UP).subtract(baseUsada);
            BigDecimal igv=ultima ? f.igv().subtract(igvUsado) : peso.signum()==0 ? BigDecimal.ZERO
                    : f.igv().multiply(pesoAcumulado).divide(peso,2,RoundingMode.HALF_UP).subtract(igvUsado);
            lineas.add(new Linea(f.clave()+":"+(d.id()==null?"fila"+i:d.id()),d.descripcion(),d.tipo(),d.cantidad(),base,igv,base.add(igv)));
            baseUsada=baseUsada.add(base);igvUsado=igvUsado.add(igv);
        }
        return new Fila(f.tipo(),f.id(),f.fecha(),f.numero(),f.tercero(),f.moneda(),f.estado(),f.ambiente(),f.base(),f.igv(),f.total(),f.incluido(),List.copyOf(lineas));
    }
    public Reporte seleccionar(Reporte original,List<String> seleccion) {
        if(seleccion==null || seleccion.isEmpty() || seleccion.size()>50000)
            throw new IllegalArgumentException("Seleccione al menos un movimiento o detalle (máximo 50000).");
        Set<String> claves=new HashSet<>(seleccion), validas=new HashSet<>();
        List<Fila> filas=new ArrayList<>();
        for(var f:original.movimientos()) {
            if(f.detalles().isEmpty()) {
                validas.add(f.clave()); if(claves.contains(f.clave())) filas.add(f);
            } else {
                f.detalles().forEach(d->validas.add(d.clave()));
                var elegidas=f.detalles().stream().filter(d->claves.contains(d.clave())).toList();
                if(!elegidas.isEmpty()) filas.add(new Fila(f.tipo(),f.id(),f.fecha(),f.numero(),f.tercero(),f.moneda(),f.estado(),f.ambiente(),
                    elegidas.stream().map(Linea::base).reduce(BigDecimal.ZERO,BigDecimal::add),
                    elegidas.stream().map(Linea::igv).reduce(BigDecimal.ZERO,BigDecimal::add),
                    elegidas.stream().map(Linea::total).reduce(BigDecimal.ZERO,BigDecimal::add),f.incluido(),elegidas));
            }
        }
        if(!validas.containsAll(claves)) throw new IllegalArgumentException("La selección ya no coincide con el periodo. Consulte nuevamente el cierre.");
        List<String> notas=new ArrayList<>(original.observaciones());
        notas.addFirst("SELECCIÓN PERSONALIZADA: importes de los movimientos y detalles elegidos. No representa el cierre completo ni una declaración tributaria. No modifica compras, ventas ni comprobantes.");
        var resumen=resumir(filas);
        var fiscal=original.fiscal()==null?null:CierreFiscal.calcular(filas,original.fiscal().documentos(),
            new RevisionMensualService.Saldo(original.periodo(),BigDecimal.ZERO,BigDecimal.ZERO,"Selección sin saldos anteriores",null,null),original.tasaRentaPorcentaje());
        return new Reporte(original.periodo(),resumen,List.copyOf(filas),notas,original.tasaRentaPorcentaje(),
                CuadrosMensuales.calcular(resumen,original.tasaRentaPorcentaje()),fiscal);
    }
    private static List<Resumen> resumir(List<Fila> filas) {
        List<Resumen> resumen=new ArrayList<>();
        for(String moneda:List.of("SOLES","DOLARES")) {
            var f=filas.stream().filter(x->x.moneda().equals(moneda)&&x.incluido()).toList();
            BigDecimal iv=sumar(f,"COMPROBANTE",true).add(sumar(f,"NOTA_CREDITO",true));
            BigDecimal ic=sumar(f,"COMPRA",true);
            resumen.add(new Resumen(moneda,sumar(f,"VENTA",false),sumar(f,"COMPRA",false),sumar(f,"VENTA",true),ic,
                    sumar(f,"COMPROBANTE",false),sumar(f,"NOTA_CREDITO",false),iv,iv.subtract(ic),sumar(f,"VENTA",true).subtract(ic)));
        }
        return resumen;
    }
    private static BigDecimal sumar(List<Fila> filas,String tipo,boolean igv) {
        return filas.stream().filter(f->f.tipo().equals(tipo)).map(f->igv?f.igv():f.total()).reduce(BigDecimal.ZERO,BigDecimal::add).setScale(2,RoundingMode.HALF_UP);
    }
}
