import { of } from 'rxjs';
import { ClasificacionDetraccion } from '../../features/catalogo/producto/producto.model';
import { TasasDetraccionService, TasaDetraccion } from './tasas-detraccion-service';
export function tasasPrueba():TasaDetraccion[]{
  return ([['MANTENIMIENTO_REPARACION','020',12],['CONSTRUCCION','030',4],['ARRENDAMIENTO','019',10],
    ['OTROS_SERVICIOS_EMPRESARIALES','022',12],['DEMAS_SERVICIOS','037',12],
    ['INTERMEDIACION_LABORAL','012',12],['MOVIMIENTO_CARGA','021',10],['COMISION_MERCANTIL','024',10],
    ['FABRICACION_ENCARGO','025',10],['TRANSPORTE_PERSONAS','026',10],['BENEFICIO_MINERALES','044',12]] as const)
    .map(([clasificacion,codigo,porcentaje])=>({clasificacion:clasificacion as ClasificacionDetraccion,codigo,nombre:clasificacion,porcentaje,version:null}));
}
export const proveedorTasasDetraccion={provide:TasasDetraccionService,useValue:{listar:()=>of(tasasPrueba())}};
