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
        panel.agregarPlantilla(excel,r);
        excel.recalcularFormulas();
        return ExcelBuilder.descargar(excel.generar(), "cierre_mensual_" + r.periodo() + (personalizado?"_seleccion":"") + ".xlsx");
    }
}
