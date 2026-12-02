import { NombreIcono } from './icono';
export type GrupoEstado = 'proforma' | 'orden' | 'mantenimiento' | 'pago' | 'movimiento' | 'reembolso';
export interface PresentacionEstado {texto:string;clase:string;icono:NombreIcono;}
type Tono = 'info' | 'success' | 'warning' | 'danger' | 'neutral';
const estado=(texto:string,tono:Tono,icono:NombreIcono):PresentacionEstado=>({texto,clase:'badge-'+tono,icono});
/** El color describe el estado, nunca sustituye su texto. Cancelar no equivale a un error de sistema. */
export function presentarEstado(grupo:GrupoEstado,valor:string|null|undefined,dias?:number|null):PresentacionEstado {
 const v=valor ?? '';
 if(grupo==='proforma') {
  switch(v){
   case 'PENDIENTE':return estado('Pendiente de respuesta','warning','proformas');
   case 'ACEPTADA':return estado('Aceptada','success','aceptar');
   case 'CONVERTIDA':return estado('Convertida en venta','info','ventas');
   case 'RECHAZADA':return estado('Rechazada por el cliente','neutral','rechazar');
   case 'VENCIDA':return estado('Vencida','danger','alerta');
  }
 }
 if(grupo==='orden' || grupo==='mantenimiento') {
  if(v==='CANCELADA' || v==='CANCELADO')return estado('Cancelada','neutral','rechazar');
  if(v==='REALIZADA' || v==='REALIZADO')return estado('Realizada','success','aceptar');
  if(v==='VENCIDO' || (v==='PENDIENTE' && dias!=null && dias<0))return estado('Visita vencida','danger','alerta');
  if(v==='PROGRAMADA')return estado('Programada','info','agenda');
  if(v==='PENDIENTE')return estado('Pendiente de atención','info','agenda');
 }
 if(grupo==='pago') {
  if(v==='PAGADO' || v==='PAGADA')return estado('Pagado','success','aceptar');
  if(v==='CONTADO')return estado('Al contado','info','cobranza');
  if(v==='PENDIENTE')return estado('Pendiente de pago','warning','cobranza');
  if(v==='ATRASADO' || v==='ATRASADA' || v==='VENCIDA' || v==='VENCIDO')return estado('Pago atrasado','danger','alerta');
 }
 if(grupo==='movimiento') {
  if(v==='VIGENTE')return estado('Vigente','info','aceptar');
  if(v==='ANULADO')return estado('Anulado','neutral','rechazar');
 }
 if(grupo==='reembolso') {
  if(v==='DEVUELTA')return estado('Reembolso registrado','success','aceptar');
  if(v==='PENDIENTE')return estado('Por reembolsar','warning','cobranza');
 }
 return estado(v || 'Sin estado','neutral','proformas');
}

/** Solo presentación: no cambia la condición de pago que calcula el servidor. */
export function fechaVencida(fecha:string|null|undefined,hoy=new Date()):boolean {
 const local=`${hoy.getFullYear()}-${String(hoy.getMonth()+1).padStart(2,'0')}-${String(hoy.getDate()).padStart(2,'0')}`;
 return !!fecha && /^\d{4}-\d{2}-\d{2}$/.test(fecha) && fecha<local;
}
