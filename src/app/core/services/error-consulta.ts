import { HttpErrorResponse } from '@angular/common/http';

export function mensajeErrorConsulta(err: HttpErrorResponse, recurso: string): string {
  const mensajes: Record<number, string> = {
    0: 'No se pudo conectar con el servidor. Compruebe su conexión y vuelva a intentar.',
    401: 'La sesión venció o no es válida. Inicie sesión de nuevo.',
    403: 'Su usuario no tiene permiso para consultar ' + recurso + '. Solicite acceso al administrador.',
    404: 'El recurso solicitado no existe. Retroceda y seleccione otro registro.',
    400: 'Revise los filtros de la consulta y vuelva a intentar.',
    409: 'La consulta entra en conflicto con otra operación. Vuelva a intentar.',
    503: 'El servicio no está disponible temporalmente. Espere un momento y vuelva a intentar.',
  };
  const mensaje = mensajes[err.status] ?? 'No se pudo consultar ' + recurso + '. Reintente; si continúa, contacte al soporte.';
  const referencia = err.headers?.get('X-Trace-ID');
  return mensaje + (referencia ? ' Referencia: ' + referencia : '');
}
