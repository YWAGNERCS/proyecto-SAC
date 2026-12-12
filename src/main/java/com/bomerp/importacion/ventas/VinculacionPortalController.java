package com.bomerp.importacion.ventas;

import com.bomerp.ventas.venta.service.VentaService;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.facturacion.facturacion.service.FacturacionService;
import com.bomerp.facturacion.facturacion.service.EmisionManualService;
import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.facturacion.comprobante.dto.ComprobanteResponseDTO;
import com.bomerp.config.ReglaNegocioException;
import com.bomerp.config.empresa.EmpresaProperties;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;

/** El XML se asocia a una venta ya registrada; nunca se vuelve a importar la venta ni sus pagos. */
@RestController
@RequestMapping("/api/v1/admin/facturacion/ventas")
public class VinculacionPortalController {
    private final VentaService ventas;private final FacturacionService facturacion;private final EmisionManualService manual;private final EmpresaProperties empresa;
    public VinculacionPortalController(VentaService ventas,FacturacionService facturacion,EmisionManualService manual,EmpresaProperties empresa){this.ventas=ventas;this.facturacion=facturacion;this.manual=manual;this.empresa=empresa;}
    @PostMapping(value="/{id}/vincular-xml",consumes="multipart/form-data")
    @Transactional
    public ComprobanteResponseDTO vincular(@PathVariable Long id,@RequestParam MultipartFile archivo) throws java.io.IOException {
        if(archivo==null||archivo.isEmpty()||archivo.getSize()>5*1024*1024||!Optional.ofNullable(archivo.getOriginalFilename()).orElse("").toLowerCase(Locale.ROOT).endsWith(".xml"))
            throw new ReglaNegocioException("Seleccione el XML original del portal SUNAT, de hasta 5 MB.");
        Venta v=ventas.obtenerParaCobro(id);manual.exigirPendiente(v);
        if(!"PORTAL".equals(v.getCanalEmision()))throw new ReglaNegocioException("Seleccione primero «Emitir en el portal SUNAT» para reservar esta venta.");
        byte[] bytes=archivo.getBytes();var d=LectorVentasAnteriores.xml(bytes,archivo.getOriginalFilename(),empresa.ruc());
        if(!d.errores.isEmpty())throw new ReglaNegocioException(String.join(" ",d.errores));
        String doc=v.getCliente().usaRuc()?v.getCliente().getRuc():v.getCliente().getDni();
        if(!Objects.equals(doc,d.documento)||!Objects.equals(v.getCliente().usaRuc()?"FACTURA":"BOLETA",d.tipo))
            throw new ReglaNegocioException("El receptor o el tipo de comprobante del XML no coincide con esta venta.");
        if(!Objects.equals(v.getMoneda()==Venta.Moneda.DOLARES?"USD":"PEN",d.moneda)||v.calcularTotal().compareTo(d.total)!=0||v.calcularSubtotal().compareTo(d.base)!=0||v.calcularIgv().compareTo(d.igv)!=0)
            throw new ReglaNegocioException("La moneda o los importes del XML no coinciden con esta venta.");
        if(d.fecha.isAfter(java.time.LocalDate.now())||d.fecha.isBefore(v.getFechaVenta())||!d.serie.matches("[A-Z0-9]{4}"))
            throw new ReglaNegocioException("Revise la fecha y la serie del comprobante del portal.");
        if(d.lineas.size()!=v.getDetalles().size())throw new ReglaNegocioException("El número de productos del XML no coincide con la venta.");
        // Se comprueba cada línea por orden, sin modificar precios, cantidades ni stock para forzar la coincidencia.
        for(int i=0;i<d.lineas.size();i++){
            var l=d.lineas.get(i);var original=v.getDetalles().get(i);
            String nombre=original.getDescripcion()!=null?original.getDescripcion():original.getProducto().getNombre();
            if(l.cantidad()!=original.getCantidad()||l.precio().compareTo(original.getPrecioUnitario())!=0||l.base().compareTo(original.calcularSubtotalDetalle())!=0||!com.bomerp.catalogo.ClaveCatalogo.normalizar(l.nombre()).equals(com.bomerp.catalogo.ClaveCatalogo.normalizar(nombre)))
                throw new ReglaNegocioException("El producto, cantidad o importe de la línea "+(i+1)+" del XML no coincide con la venta.");
        }
        if(v.getTipoDeduccion()==Venta.TipoDeduccion.DETRACCION){
            if(!"DETRACCION".equals(d.deduccion)||!Objects.equals(d.codigo,v.getCodigoDetraccion())||d.porcentaje.compareTo(v.getPorcentajeDeduccion())!=0||d.deposito==null||d.deposito.compareTo(v.detraccionEnSoles())!=0)
                throw new ReglaNegocioException("La detracción del XML no coincide con la venta.");
        } else if(!"NINGUNA".equals(d.deduccion))throw new ReglaNegocioException("El XML declara una detracción que no corresponde a la venta.");
        if(v.getTipoDeduccion()==Venta.TipoDeduccion.RETENCION)throw new ReglaNegocioException("Las ventas con retención requieren revisión antes de vincular su XML.");
        var condiciones=com.bomerp.facturacion.comprobante.entity.CondicionesPagoEmision.calcular(v,ventas.pagoDirectoHasta(v,d.fecha),d.fecha);
        if(condiciones.tipo()==Venta.TipoPago.CREDITO){
            if(d.creditoXml==null||d.creditoXml.compareTo(condiciones.pendiente())!=0||d.cuotas.size()!=condiciones.cuotas().size())throw new ReglaNegocioException("La forma de pago o las cuotas del XML no coinciden con el saldo de la venta a la fecha de emisión.");
            for(int i=0;i<d.cuotas.size();i++)if(!Objects.equals(d.cuotas.get(i).getVencimiento(),condiciones.cuotas().get(i).getVencimiento())||d.cuotas.get(i).getMonto().compareTo(condiciones.cuotas().get(i).getMonto())!=0)
                throw new ReglaNegocioException("Revise los importes y vencimientos de las cuotas del XML.");
        } else if(d.creditoXml!=null||!d.cuotas.isEmpty())throw new ReglaNegocioException("El XML declara crédito para una venta al contado.");
        Comprobante c=new Comprobante();c.setVenta(v);c.setImportado(true);c.setSerie(d.serie);c.setNumero(d.numero);c.setFechaEmision(d.fecha);c.setTipo(Comprobante.TipoComprobante.valueOf(d.tipo));c.setTotal(d.total);c.fijarReceptor(v.getCliente());c.setReceptorNombre(d.cliente);
        c.fijarCondicionesPago(condiciones);
        c.getEnvio().setXmlFirmado(bytes);c.getEnvio().setMensaje("XML del portal vinculado a la venta. Aceptación SUNAT sin verificar. No se reenvía desde SGE-JD.");
        c=facturacion.guardarDelPortal(c);
        com.bomerp.seguridad.acceso.DetalleHistorial.anotar("Vinculó el XML "+d.clave()+" a la venta #"+id+" sin emitir otro comprobante ni modificar stock, pagos o visitas.");
        return ComprobanteResponseDTO.desdeEntidad(c);
    }
}
