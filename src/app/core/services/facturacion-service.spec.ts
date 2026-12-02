import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { FacturacionService } from './facturacion-service';
import { ApiService } from './api-service';

describe('Rutas de devolución parcial', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  it('consulta las líneas en la API del backend', () => {
    const servicio = TestBed.inject(FacturacionService);
    let numero = '';
    servicio.opcionesNota(47).subscribe(r => numero = r.numero);
    const solicitud = http.expectOne(TestBed.inject(ApiService).buildUrl('/v1/admin/facturacion/47/devolucion-parcial'));
    expect(solicitud.request.method).toBe('GET');
    solicitud.flush({ comprobanteId: 47, numero: 'B001-3', moneda: 'SOLES', lineas: [] });
    expect(numero).toBe('B001-3');
  });
  it('registra la nota en la API, conservando el cuerpo', () => {
    const cuerpo = { solicitudId: 'prueba', motivo: 'Devolución de prueba', lineas: [] };
    TestBed.inject(FacturacionService).emitirNota(47, cuerpo).subscribe();
    const solicitud = http.expectOne(TestBed.inject(ApiService).buildUrl('/v1/admin/facturacion/47/devolucion-parcial'));
    expect(solicitud.request.method).toBe('POST');
    expect(solicitud.request.body).toEqual(cuerpo);
    solicitud.flush({ id: 8 });
  });
});
