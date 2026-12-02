import { ProformaResponse } from './proforma.model';
type Envio = Pick<ProformaResponse,'enviadoCorreo'|'ultimoEstadoCorreo'>;
export function estadoCorreo(p:Envio,enviando=false) {
 if(enviando) return {texto:'Enviando…',clase:'badge-info',detalle:'Espere el resultado antes de volver a enviar.'};
 if(p.ultimoEstadoCorreo==='ENVIADO_SIN_PDF') return {texto:'Enviado sin PDF',clase:'badge-warning',detalle:'El correo salió sin el archivo PDF. Revise el documento y vuelva a enviarlo.'};
 if(p.ultimoEstadoCorreo==='FALLO') return {texto:p.enviadoCorreo?'Último reenvío fallido':'No enviado: error',clase:'badge-danger',detalle:p.enviadoCorreo?'Existe un envío anterior registrado; el último reenvío falló.':'No se pudo enviar. Revise los datos y reintente.'};
 if(p.ultimoEstadoCorreo==='SIN_CORREO') return {texto:p.enviadoCorreo?'Enviado antes · falta correo':'Sin correo del cliente',clase:'badge-warning',detalle:'Complete el correo del cliente antes de enviar.'};
 if(p.ultimoEstadoCorreo==='ENVIADO') return {texto:'Enviado',clase:'badge-success',detalle:'Envío con PDF registrado. No confirma que el cliente lo haya leído.'};
 if(p.enviadoCorreo) return {texto:'Enviado',clase:'badge-success',detalle:'Envío de correo registrado anteriormente, sin detalle del adjunto o la fecha. No confirma lectura.'};
 return {texto:'Por enviar',clase:'badge-warning',detalle:'No hay un envío por correo registrado. Descargar el PDF no lo envía al cliente.'};
}
