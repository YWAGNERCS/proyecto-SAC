import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { ApiService } from './api-service';
import { ClasificacionDetraccion } from '../../features/catalogo/producto/producto.model';

export interface TasaDetraccion {
  clasificacion: ClasificacionDetraccion; codigo:string; nombre:string; porcentaje:number;
  version:number|null; actualizadoPor?:string|null; fechaActualizacion?:string|null;
}
@Injectable({providedIn:'root'})
export class TasasDetraccionService {
  private readonly http=inject(HttpClient);
  private readonly api=inject(ApiService);
  listar(){return this.http.get<TasaDetraccion[]>(this.api.buildUrl('/v1/admin/configuracion/detracciones'));}
  guardar(tasas:TasaDetraccion[]){return this.http.put<TasaDetraccion[]>(this.api.buildUrl('/v1/admin/configuracion/detracciones'),
    tasas.map(t=>({clasificacion:t.clasificacion,porcentaje:t.porcentaje,version:t.version})));}
}
