import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { ApiService } from '../../../core/services/api-service';
import { AreaProducto } from './producto.model';

@Injectable({ providedIn: 'root' })
export class AreaProductoService {
  private readonly http = inject(HttpClient);
  private readonly api = inject(ApiService);
  private readonly resource = '/v1/admin/areas-producto';
  listar() { return this.http.get<AreaProducto[]>(this.api.buildUrl(this.resource)); }
  crear(nombre: string) { return this.http.post<AreaProducto>(this.api.buildUrl(this.resource), { nombre }); }
}
