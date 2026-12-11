package com.bomerp.reportes.mensual;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import com.bomerp.config.exportacion.ExcelBuilder;
import static com.bomerp.config.exportacion.ExcelBuilder.*;

@RestController
@RequestMapping("/api/v1/admin/reportes/cierre-mensual")
public class CierreMensualController {
    private final CierreMensualService servicio;
    public CierreMensualController(CierreMensualService servicio){this.servicio=servicio;}
    @GetMapping
    public CierreMensualService.Reporte obtener(@RequestParam int anio,@RequestParam int mes,
            @RequestParam(required=false) java.math.BigDecimal tasaRenta){return servicio.obtener(anio,mes,tasaRenta);}
    public ResponseEntity<byte[]> exportar(int anio,int mes) throws java.io.IOException { return exportar(anio,mes,null); }
    @GetMapping("/exportar")
    public ResponseEntity<byte[]> exportar(@RequestParam int anio,@RequestParam int mes,
            @RequestParam(required=false) java.math.BigDecimal tasaRenta) throws java.io.IOException {
        var r=servicio.obtener(anio,mes,tasaRenta);
        return excel(r, false);
    }
    public record Seleccion(java.util.List<String> claves) {}
    public ResponseEntity<byte[]> exportarSeleccion(int anio,int mes,Seleccion seleccion) throws java.io.IOException {
        return exportarSeleccion(anio,mes,null,seleccion);
    }
    @PostMapping("/exportar")
    public ResponseEntity<byte[]> exportarSeleccion(@RequestParam int anio,@RequestParam int mes,
            @RequestParam(required=false) java.math.BigDecimal tasaRenta, @RequestBody Seleccion seleccion) throws java.io.IOException {
        return excel(servicio.seleccionar(servicio.obtener(anio,mes,tasaRenta),seleccion.claves()),true);
    }
    private ResponseEntity<byte[]> excel(CierreMensualService.Reporte r,boolean personalizado) throws java.io.IOException {
        ExcelBuilder excel = new ExcelBuilder();
        var panel = new PanelMensualExcel();
        panel.agregar(excel,r,personalizado);
        var hoja = excel.hoja("Operaciones", "Operaciones del mes", "Periodo " + r.periodo(),
                texto("Tipo"), entero("ID"), fecha("Fecha"), texto("Documento / referencia"),
                texto("Cliente / proveedor"), texto("Moneda"), texto("Estado"), texto("Ambiente"),
                moneda("Base sin IGV"), moneda("IGV"), moneda("Total con IGV"), texto("Incluido en su bloque"))
                .presentacion(TablasMensualesExcel::operaciones);
        for (var f : r.movimientos()) {
            hoja.fila(f.tipo(),f.id(),f.fecha(),f.numero(),f.tercero(),f.moneda(),f.estado(),f.ambiente(),
                    f.base(),f.igv(),f.total(),f.incluido()?"Sí":"No");
        }
        var detalle=excel.hoja("Productos y servicios", "Productos y servicios de las operaciones", "Periodo " + r.periodo(),
                texto("Movimiento"),texto("Documento"),texto("Cliente / proveedor"),texto("Moneda"),
                texto("Producto / servicio"),texto("Tipo"),entero("Cantidad"),moneda("Base sin IGV"),moneda("IGV"),moneda("Total con IGV"))
                .presentacion(TablasMensualesExcel::productos);
        for(var f:r.movimientos()) for(var d:f.detalles())
            detalle.fila(f.tipo(),f.numero(),f.tercero(),f.moneda(),d.descripcion(),d.tipoProducto(),d.cantidad(),d.base(),d.igv(),d.total());
        if(!personalizado && r.cobranza()!=null) {
            var cobros=excel.hoja("Cobros y pendientes","Cobranza de las ventas del periodo · estado actual",
                    "Periodo "+r.periodo()+". Incluye cobros posteriores al mes. Constancias y dinero recibido por JD se muestran separados.",
                    entero("Venta"),fecha("Fecha de venta"),texto("Cliente"),texto("Moneda"),moneda("Venta vigente con IGV"),
                    moneda("Constancias acreditadas"),moneda("Recibido directamente por JD"),moneda("Pendiente de pago a JD"),
                    moneda("Constancias por acreditar"),moneda("Saldo total pendiente"),moneda("Pendiente de devolver"),texto("Aclaración"));
            for(var fila:r.cobranza().ventas()) {
                var i=fila.importes();
                cobros.fila(fila.ventaId(),fila.fechaVenta(),fila.cliente(),i.moneda(),i.importeVigente(),i.deduccionesRegistradas(),
                        i.dineroRecibidoJD()==null?"Sin desglose":i.dineroRecibidoJD(),i.saldoPorCobrarJD(),i.deduccionesPendientes(),i.saldoVenta(),i.reembolsosPendientes(),
                        i.contadoDeclarado()?"Pago declarado al registrar al contado; no tiene un cobro individual asociado.":"");
            }
        }
        panel.agregarPlantilla(excel,r);
        excel.recalcularFormulas();
        return ExcelBuilder.descargar(excel.generar(), "cierre_mensual_" + r.periodo() + (personalizado?"_seleccion":"") + ".xlsx");
    }
}
