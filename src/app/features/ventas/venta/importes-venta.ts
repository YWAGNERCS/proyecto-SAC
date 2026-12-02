import { VentaResponse,DetalleVentaResponse } from './venta.model';
export function importeVigente(v:Pick<VentaResponse,'total'|'creditoDevoluciones'|'importeVigente'|'estado'>):number {
 if(v.importeVigente!=null) return Number(v.importeVigente);
 return v.estado==='ANULADA' ? 0 : Math.max(0,Number(v.total)-Number(v.creditoDevoluciones ?? 0));
}
export function cantidadConservada(d:DetalleVentaResponse):number { return d.cantidadVigente ?? Math.max(0,d.cantidad-Number(d.cantidadDevuelta ?? 0)); }
export function subtotalConservado(d:DetalleVentaResponse):number { return d.subtotalVigente ?? (d.cantidad ? Number(d.subtotalDetalle)*cantidadConservada(d)/d.cantidad : 0); }
