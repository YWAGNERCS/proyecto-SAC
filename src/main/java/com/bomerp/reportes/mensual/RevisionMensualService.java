package com.bomerp.reportes.mensual;

import com.bomerp.compras.compra.service.CompraService;
import com.bomerp.facturacion.facturacion.service.FacturacionService;
import com.bomerp.config.ReglaNegocioException;
import com.bomerp.config.RecursoNoEncontradoException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.*;
import java.time.*;
import java.util.*;

@Service @Transactional(readOnly=true)
public class RevisionMensualService {
    private final RevisionDocumentoRepository revisiones;
    private final SaldoAnteriorRepository saldos;
    private final CompraService compras;
    private final FacturacionService facturacion;
    public RevisionMensualService(RevisionDocumentoRepository revisiones,SaldoAnteriorRepository saldos,
            CompraService compras,FacturacionService facturacion) {
        this.revisiones=revisiones;this.saldos=saldos;this.compras=compras;this.facturacion=facturacion;
    }
    public record Documento(String clave,LocalDate fecha,String numero,String tercero,String moneda,BigDecimal igv,
            String periodo,String estadoCredito,BigDecimal creditoValidado,String sustento,String usuario,Long version) {}
    public record Revision(String periodo,String estadoCredito,BigDecimal creditoValidado,String sustento,Long version) {}
    public record Saldo(String periodo,BigDecimal igv,BigDecimal renta,String sustento,String usuario,Long version) {}

    public static YearMonth periodo(String texto) {
        if(texto==null || !texto.matches("20\\d{2}-(0[1-9]|1[0-2])")) throw new IllegalArgumentException("Indique un periodo entre 2000-01 y 2099-12.");
        return YearMonth.parse(texto);
    }
    private static String sustento(String texto) {
        if(texto==null || texto.trim().length()<5 || texto.trim().length()>500)
            throw new IllegalArgumentException("Indique el sustento de la revisión (5 a 500 caracteres).");
        return texto.trim();
    }
    public Map<String,RevisionDocumentoMensual> revisiones() {
        var mapa=new HashMap<String,RevisionDocumentoMensual>();revisiones.findAll().forEach(r->mapa.put(r.getClave(),r));return mapa;
    }
    public Saldo saldo(String periodo) {
        periodo(periodo);
        return saldos.findById(periodo).map(s->new Saldo(s.getPeriodo(),s.getIgv(),s.getRenta(),s.getSustento(),s.getUsuario(),s.getVersion()))
            .orElse(new Saldo(periodo,BigDecimal.ZERO,BigDecimal.ZERO,"",null,null));
    }
    private Documento documento(String clave,LocalDate fecha,String numero,String tercero,String moneda,BigDecimal igv,
            Map<String,RevisionDocumentoMensual> mapa) {
        var r=mapa.get(clave);
        return new Documento(clave,fecha,numero,tercero,moneda,igv,r==null?YearMonth.from(fecha).toString():r.getPeriodo(),
            r==null?"PENDIENTE":r.getEstadoCredito(),r==null?BigDecimal.ZERO:r.getCreditoValidado(),
            r==null?"":r.getSustento(),r==null?null:r.getUsuario(),r==null?null:r.getVersion());
    }
    public List<Documento> documentos(String origen) {
        var p=periodo(origen);var mapa=revisiones();var lista=new ArrayList<Documento>();
        for(var c:compras.buscar(p.atDay(1),p.atEndOfMonth(),null))
            lista.add(documento("COMPRA:"+c.getId(),c.getFechaCompra(),c.getNumeroFactura(),c.getProveedor().getNombreORazonSocial(),
                c.getMoneda().name(),c.getIgv()!=null?c.getIgv():c.getTotal().subtract(com.bomerp.compras.compra.entity.Compra.sinIgv(c.getTotal())),mapa));
        for(var n:facturacion.notasEntre(p.atDay(1),p.atEndOfMonth())) {
            var c=n.getComprobanteReferencia();
            lista.add(documento("NOTA_CREDITO:"+n.getId(),n.getFechaEmision(),n.getSerie()+"-"+n.getNumero(),
                c.getReceptorNombre(),c.getVenta().getMoneda().name(),n.calcularIgv(),mapa));
        }
        return lista;
    }
    private Documento obtener(String clave) {
        if(clave==null || !clave.matches("(COMPRA|NOTA_CREDITO):[1-9]\\d*")) throw new IllegalArgumentException("Seleccione una compra o nota de crédito válida.");
        long id=Long.parseLong(clave.substring(clave.indexOf(':')+1));LocalDate fecha;
        if(clave.startsWith("COMPRA:")) fecha=compras.buscarPorId(id).orElseThrow(()->new RecursoNoEncontradoException("Compra no encontrada")).getFechaCompra();
        else fecha=facturacion.notasPorIds(List.of(id)).stream().findFirst().orElseThrow(()->new RecursoNoEncontradoException("Nota de crédito no encontrada")).getFechaEmision();
        return documentos(YearMonth.from(fecha).toString()).stream().filter(d->d.clave().equals(clave)).findFirst().orElseThrow();
    }
    @Transactional
    public Documento guardar(String clave,Revision pedido,String usuario) {
        if(pedido==null)throw new IllegalArgumentException("Complete la revisión contable.");
        var d=obtener(clave);var p=periodo(pedido.periodo());
        if(p.isBefore(YearMonth.from(d.fecha()))) throw new IllegalArgumentException("El periodo contable no puede ser anterior al documento.");
        if(p.isAfter(YearMonth.now())) throw new IllegalArgumentException("No se puede revisar un periodo futuro.");
        String estado=pedido.estadoCredito();
        if(!List.of("PENDIENTE","VALIDADO","NO_APLICA").contains(estado==null?"":estado)) throw new IllegalArgumentException("Seleccione el estado del crédito fiscal.");
        BigDecimal credito=BigDecimal.ZERO;
        if(clave.startsWith("COMPRA:") && "VALIDADO".equals(estado)) {
            credito=pedido.creditoValidado();
            if(credito==null || credito.signum()<0 || credito.compareTo(d.igv())>0 || credito.scale()>2)
                throw new IllegalArgumentException("El crédito validado debe estar entre cero y el IGV de la compra, con hasta dos decimales.");
        }
        var r=revisiones.findById(clave).orElseGet(RevisionDocumentoMensual::new);
        if(!Objects.equals(r.getVersion(),pedido.version())) throw new ReglaNegocioException("La revisión cambió. Vuelva a cargar el documento antes de guardar.");
        r.setClave(clave);r.setPeriodo(p.toString());r.setEstadoCredito(clave.startsWith("COMPRA:")?estado:"NO_APLICA");
        r.setCreditoValidado(credito);r.setSustento(sustento(pedido.sustento()));r.setUsuario(usuario);r.setActualizado(LocalDateTime.now());
        revisiones.saveAndFlush(r);return obtener(clave);
    }
    @Transactional
    public Saldo guardarSaldo(String periodo,Saldo pedido,String usuario) {
        if(pedido==null)throw new IllegalArgumentException("Complete los saldos anteriores.");
        var p=periodo(periodo);if(p.isAfter(YearMonth.now()))throw new IllegalArgumentException("No se puede revisar un periodo futuro.");
        for(var monto:Arrays.asList(pedido.igv(),pedido.renta())) if(monto==null || monto.signum()<0 || monto.scale()>2 || monto.compareTo(new BigDecimal("999999999999.99"))>0)
            throw new IllegalArgumentException("Los saldos deben ser positivos o cero, con hasta dos decimales.");
        var s=saldos.findById(periodo).orElseGet(SaldoAnteriorMensual::new);
        if(!Objects.equals(s.getVersion(),pedido.version()))throw new ReglaNegocioException("Los saldos cambiaron. Vuelva a consultar antes de guardar.");
        s.setPeriodo(periodo);s.setIgv(pedido.igv());s.setRenta(pedido.renta());s.setSustento(sustento(pedido.sustento()));
        s.setUsuario(usuario);s.setActualizado(LocalDateTime.now());saldos.saveAndFlush(s);return saldo(periodo);
    }
}
