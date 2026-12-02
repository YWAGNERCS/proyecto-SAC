import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController,provideHttpClientTesting } from '@angular/common/http/testing';
import { VentaService } from './venta-service';
import { ApiService } from '../../../core/services/api-service';
describe('Cierre de devolución total',()=>{
 it('envía solo el cierre a la API sin pedir otra nota',()=>{
 TestBed.configureTestingModule({providers:[provideHttpClient(),provideHttpClientTesting()]});
 const http=TestBed.inject(HttpTestingController);
 TestBed.inject(VentaService).cerrarDevolucion(470,'Cierre por devolución del cliente').subscribe();
 const r=http.expectOne(TestBed.inject(ApiService).buildUrl('/v1/admin/ventas/470/cerrar-devolucion'));
 expect(r.request.method).toBe('PATCH');expect(r.request.body).toEqual({motivo:'Cierre por devolución del cliente'});r.flush({});http.verify();
 });
 it('consulta una venta por su identificador para abrir su página directamente',()=>{
  TestBed.configureTestingModule({providers:[provideHttpClient(),provideHttpClientTesting()]});
  const http=TestBed.inject(HttpTestingController);
  TestBed.inject(VentaService).obtener(492).subscribe();
  const r=http.expectOne(TestBed.inject(ApiService).buildUrl('/v1/admin/ventas/492'));
  expect(r.request.method).toBe('GET');r.flush({id:492});http.verify();
 });

});
