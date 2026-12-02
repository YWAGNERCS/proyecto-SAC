import { VentaResponse } from './venta.model';
export function totalmenteDevuelta(v: Pick<VentaResponse,'total'|'creditoDevoluciones'>):boolean {
 return Number(v.total)>0 && Number(v.creditoDevoluciones ?? 0)>=Number(v.total);
}
export function etiquetaCobro(v:Pick<VentaResponse,'total'|'creditoDevoluciones'|'estadoPago'>):string {
 if(totalmenteDevuelta(v)) return 'Sin saldo: compensado por devolución';
 if(Number(v.creditoDevoluciones ?? 0)>0 && v.estadoPago==='PAGADO') return 'Saldo cubierto (incluye devolución)';
 return v.estadoPago;
}

/** El saldo compensado por una devolución se distingue del dinero efectivamente pagado. */
export function claseCobro(v: Pick<VentaResponse,'total'|'creditoDevoluciones'|'estadoPago'>):string {
 if(totalmenteDevuelta(v)) return 'badge-neutral';
 if(Number(v.creditoDevoluciones ?? 0)>0 && v.estadoPago==='PAGADO') return 'badge-info';
 return v.estadoPago==='PAGADO' ? 'badge-success' : v.estadoPago==='ATRASADO' ? 'badge-danger' : 'badge-warning';
}
