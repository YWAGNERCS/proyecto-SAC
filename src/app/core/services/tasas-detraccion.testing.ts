import { of } from 'rxjs';
import { ClasificacionDetraccion } from '../../features/catalogo/producto/producto.model';
import { TasasDetraccionService, TasaDetraccion } from './tasas-detraccion-service';
export function tasasPrueba():TasaDetraccion[]{
  return ([['MANTENIMIENTO_REPARACION','020',12],['CONSTRUCCION','030',4],['ARRENDAMIENTO','019',10],
    ['OTROS_SERVICIOS_EMPRESARIALES','022',12],['DEMAS_SERVICIOS','037',12]] as const)
    .map(([clasificacion,codigo,porcentaje])=>({clasificacion:clasificacion as ClasificacionDetraccion,codigo,nombre:clasificacion,porcentaje,version:null}));
}
export const proveedorTasasDetraccion={provide:TasasDetraccionService,useValue:{listar:()=>of(tasasPrueba())}};
