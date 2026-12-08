package com.bomerp.reportes.mensual;

import java.math.*;
import java.time.YearMonth;
import java.util.*;

/** Cálculo documental: originales menos notas una sola vez, crédito revisado y saldos separados. */
public final class CierreFiscal {
    private CierreFiscal() {}
    public record Documento(String periodo,String estado,BigDecimal credito,BigDecimal igvOriginal,String sustento) {}
    public record Total(String moneda,BigDecimal ingresosNetos,BigDecimal igvVentas,BigDecimal creditoValidado,
            BigDecimal igvPendiente,BigDecimal igvNoAplicable,BigDecimal saldoIgvAnterior,BigDecimal saldoRentaAnterior,
            BigDecimal igvAPagar,BigDecimal saldoIgvSiguiente,BigDecimal rentaBruta,BigDecimal rentaAPagar,
            BigDecimal saldoRentaSiguiente,BigDecimal totalEstimado,int comprasPendientes) {}
    public record Resumen(List<Total> totales,RevisionMensualService.Saldo saldoAnterior,Map<String,Documento> documentos) {}

    public static Resumen calcular(List<CierreMensualService.Fila> filas,Map<String,Documento> documentos,
            RevisionMensualService.Saldo saldos,BigDecimal tasa) {
        List<Total> salida=new ArrayList<>();
        for(String moneda:List.of("SOLES","DOLARES")) {
            BigDecimal base=BigDecimal.ZERO,igv=BigDecimal.ZERO,credito=BigDecimal.ZERO,pendiente=BigDecimal.ZERO,noAplicable=BigDecimal.ZERO;
            int cantidad=0;
            for(var f:filas) if(f.moneda().equals(moneda)&&f.incluido()) {
                if(f.tipo().equals("COMPROBANTE")||f.tipo().equals("NOTA_CREDITO")) {base=base.add(f.base());igv=igv.add(f.igv());}
                if(f.tipo().equals("COMPRA")) {
                    var d=documentos.get(f.clave());
                    if(d==null || "PENDIENTE".equals(d.estado())) {pendiente=pendiente.add(f.igv());cantidad++;}
                    else if("VALIDADO".equals(d.estado())) {
                        BigDecimal usado=d.igvOriginal().signum()==0?BigDecimal.ZERO:d.credito().multiply(f.igv()).divide(d.igvOriginal(),2,RoundingMode.HALF_UP).min(f.igv());
                        credito=credito.add(usado);noAplicable=noAplicable.add(f.igv().subtract(usado));
                    } else noAplicable=noAplicable.add(f.igv());
                }
            }
            boolean pen=moneda.equals("SOLES");
            BigDecimal anteriorIgv=pen?saldos.igv():BigDecimal.ZERO,anteriorRenta=pen?saldos.renta():BigDecimal.ZERO;
            BigDecimal diferencia=igv.subtract(credito).subtract(anteriorIgv);
            BigDecimal renta=pen?base.max(BigDecimal.ZERO).multiply(tasa).movePointLeft(2).setScale(0,RoundingMode.HALF_UP).setScale(2):null;
            BigDecimal rentaPagar=pen?renta.subtract(anteriorRenta).max(BigDecimal.ZERO):null;
            salida.add(new Total(moneda,base,igv,credito,pendiente,noAplicable,anteriorIgv,anteriorRenta,
                diferencia.max(BigDecimal.ZERO),diferencia.negate().max(BigDecimal.ZERO),renta,rentaPagar,
                pen?anteriorRenta.subtract(renta).max(BigDecimal.ZERO):null,
                pen?diferencia.max(BigDecimal.ZERO).add(rentaPagar):null,cantidad));
        }
        return new Resumen(List.copyOf(salida),saldos,Map.copyOf(documentos));
    }
    public static Map<String,Documento> documentos(List<CierreMensualService.Fila> filas,Map<String,RevisionDocumentoMensual> revisiones) {
        var mapa=new HashMap<String,Documento>();
        for(var f:filas) if(f.tipo().equals("COMPRA")||f.tipo().equals("NOTA_CREDITO")) {
            var r=revisiones.get(f.clave());
            mapa.put(f.clave(),new Documento(r==null?YearMonth.from(f.fecha()).toString():r.getPeriodo(),
                r==null?"PENDIENTE":r.getEstadoCredito(),r==null?BigDecimal.ZERO:r.getCreditoValidado(),f.igv().abs(),r==null?"":r.getSustento()));
        }
        return mapa;
    }
}
