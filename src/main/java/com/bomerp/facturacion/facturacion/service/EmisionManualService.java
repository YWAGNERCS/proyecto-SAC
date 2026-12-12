package com.bomerp.facturacion.facturacion.service;

import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.venta.service.VentaService;
import com.bomerp.facturacion.comprobante.repository.ComprobanteRepository;
import com.bomerp.facturacion.comprobante.dto.ComprobanteResponseDTO;
import com.bomerp.facturacion.ose.integration.OseClient;
import com.bomerp.config.ReglaNegocioException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;

@Service
public class EmisionManualService {
    private final VentaService ventas;
    private final FacturacionService facturacion;
    private final ComprobanteRepository comprobantes;
    private final OseClient ose;
    private final tools.jackson.databind.ObjectMapper mapper;
    public EmisionManualService(VentaService ventas,FacturacionService facturacion,ComprobanteRepository comprobantes,OseClient ose,tools.jackson.databind.ObjectMapper mapper){
        this.ventas=ventas;this.facturacion=facturacion;this.comprobantes=comprobantes;this.ose=ose;this.mapper=mapper;
    }
    public record Linea(Long id,String descripcion,int cantidad,BigDecimal precio,BigDecimal descuento,BigDecimal subtotal) {}
    public record Cuota(java.time.LocalDate vencimiento,BigDecimal monto) {}
    public record Revision(String huella,String ambiente,String canal,String cliente,String documento,String direccion,
        String moneda,BigDecimal total,BigDecimal deduccion,BigDecimal neto,List<Linea> lineas,String pago,
        java.time.LocalDate vencimiento,List<Cuota> cuotas,String codigo,BigDecimal deposito,String tipoDeduccion,BigDecimal porcentaje,BigDecimal pagadoAntes) {}
    public record TextoLinea(Long id,String descripcion) {}
    public record Confirmacion(String huella,String ambiente,String cliente,String direccion,List<TextoLinea> lineas) {}

    public void exigirPendiente(Venta v){
        if(v.esImportada()||v.getEstado()!=Venta.EstadoVenta.REGISTRADA)throw new ReglaNegocioException("Solo se puede emitir una venta registrada y no importada.");
        if(v.getComprobanteId()!=null||comprobantes.findByVentaIdAndReemplazadoFalse(v.getId()).isPresent())
            throw new ReglaNegocioException("La venta ya tiene comprobante. No se emitirá ni vinculará otro.");
    }
    @Transactional(readOnly=true)
    public Revision revisar(Long id){return revision(ventas.obtenerPorIdPublico(id));}
    private Revision revision(Venta v){
        exigirPendiente(v);
        var cli=v.getCliente();var ambiente=ose.ambiente();
        var fecha=java.time.LocalDate.now();
        var condiciones=com.bomerp.facturacion.comprobante.entity.CondicionesPagoEmision.calcular(v,ventas.pagoDirectoHasta(v,fecha),fecha);
        var datos=new Revision(null,ambiente==null?"NO_CONFIGURADO":ambiente.name(),v.getCanalEmision(),cli.getNombreORazonSocial(),cli.usaRuc()?cli.getRuc():cli.getDni(),cli.getDireccion(),
            v.getMoneda().name(),v.calcularTotal(),v.getMontoDeduccion(),condiciones.pendiente(),
            v.getDetalles().stream().sorted(Comparator.comparing(com.bomerp.ventas.detalleventa.entity.DetalleVenta::getId)).map(l->new Linea(l.getId(),l.getDescripcion()!=null?l.getDescripcion():l.getProducto().getNombre(),l.getCantidad(),l.getPrecioUnitario(),l.getDescuentoPorcentaje(),l.calcularSubtotalDetalle())).toList(),
            condiciones.tipo().name(),condiciones.vencimiento(),condiciones.cuotas().stream().map(c->new Cuota(c.getVencimiento(),c.getMonto())).toList(),v.getCodigoDetraccion(),v.getMontoDetraccionSoles(),v.getTipoDeduccion().name(),v.getPorcentajeDeduccion(),condiciones.pagadoAntes());
        String huella;
        try{huella=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(mapper.writeValueAsBytes(datos)));}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
        return new Revision(huella,datos.ambiente(),datos.canal(),datos.cliente(),datos.documento(),datos.direccion(),datos.moneda(),datos.total(),datos.deduccion(),datos.neto(),datos.lineas(),datos.pago(),datos.vencimiento(),datos.cuotas(),datos.codigo(),datos.deposito(),datos.tipoDeduccion(),datos.porcentaje(),datos.pagadoAntes());
    }
    @Transactional
    public ComprobanteResponseDTO confirmar(Long id,Confirmacion pedido){
        Venta v=ventas.obtenerParaCobro(id);Revision actual=revision(v);
        if(pedido==null||!Objects.equals(pedido.huella(),actual.huella()))throw new ReglaNegocioException("La venta cambió. Vuelva a revisar antes de enviar.");
        if(!Objects.equals(pedido.ambiente(),actual.ambiente())||!Set.of("PRODUCCION","BETA","SIMULADO").contains(actual.ambiente()))
            throw new ReglaNegocioException("El ambiente cambió o no está configurado. Vuelva a revisar.");
        if("PORTAL".equals(v.getCanalEmision()))throw new ReglaNegocioException("Esta venta está reservada para el portal SUNAT. Vincule su XML.");
        if(pedido.cliente()==null||pedido.cliente().isBlank()||pedido.cliente().trim().length()>150||pedido.direccion()==null||pedido.direccion().length()>200)
            throw new ReglaNegocioException("Revise razón social o nombre (hasta 150 caracteres) y dirección (hasta 200).");
        if(v.getCliente().usaRuc()&&pedido.direccion().isBlank())throw new ReglaNegocioException("La factura requiere la dirección del receptor.");
        if(pedido.lineas()==null||pedido.lineas().size()!=v.getDetalles().size())throw new ReglaNegocioException("Las líneas no corresponden a esta venta.");
        var detalles=v.getDetalles().stream().sorted(Comparator.comparing(com.bomerp.ventas.detalleventa.entity.DetalleVenta::getId)).toList();
        for(int i=0;i<pedido.lineas().size();i++){
            var l=pedido.lineas().get(i);var d=detalles.get(i);
            if(l==null||!Objects.equals(l.id(),d.getId())||l.descripcion()==null||l.descripcion().isBlank()||l.descripcion().trim().length()>150)
                throw new ReglaNegocioException("Revise las descripciones (hasta 150 caracteres) y el orden de las líneas.");
            d.setDescripcion(l.descripcion().trim());
        }
        var c=facturacion.emitirComprobanteParaVenta(id);
        c.setReceptorNombre(pedido.cliente().trim());c.setReceptorDireccion(pedido.direccion().trim());
        com.bomerp.seguridad.acceso.DetalleHistorial.anotar("Confirmó la emisión desde SGE-JD de la venta #"+id+" tras revisar los datos del comprobante. Ambiente: "+actual.ambiente());
        return ComprobanteResponseDTO.desdeEntidad(c);
    }
    @Transactional
    public Revision reservarPortal(Long id){
        Venta v=ventas.obtenerParaCobro(id);exigirPendiente(v);v.setCanalEmision("PORTAL");
        com.bomerp.seguridad.acceso.DetalleHistorial.anotar("Reservó la venta #"+id+" para emitir en el portal SUNAT. Emisión desde SGE-JD bloqueada.");
        return revision(v);
    }
    @Transactional
    public Revision liberarPortal(Long id,boolean confirmaNoEmitido){
        Venta v=ventas.obtenerParaCobro(id);exigirPendiente(v);
        if(!confirmaNoEmitido)throw new ReglaNegocioException("Confirme que NO emitió el comprobante en el portal antes de cambiar de canal.");
        v.setCanalEmision(null);
        com.bomerp.seguridad.acceso.DetalleHistorial.anotar("Declaró que no emitió en el portal y liberó la venta #"+id+" para emisión desde SGE-JD.");
        return revision(v);
    }
}
