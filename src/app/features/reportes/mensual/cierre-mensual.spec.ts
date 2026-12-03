import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { CierreMensualComponent } from './cierre-mensual';
import { DescargaService } from '../../../core/services/descarga-service';
import { of } from 'rxjs';
import { vi } from 'vitest';
describe('Cierre mensual', () => {
  it('consulta el periodo y exporta el mismo mes mostrado aunque cambie el selector', async () => {
    const descargarSeleccion = vi.fn(() => of(undefined));
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: DescargaService, useValue: { descargarSeleccion } },
      ],
    });
    const fixture = TestBed.createComponent(CierreMensualComponent);
    const http = TestBed.inject(HttpTestingController);
    const req = http.expectOne((r) => r.url.endsWith('/reportes/cierre-mensual'));
    req.flush({
      periodo: '2026-11',
      resumen: [],
      movimientos: [
        {
          tipo: 'VENTA',
          id: 1,
          total: 118,
          moneda: 'SOLES',
          detalles: [
            {
              clave: 'VENTA:1:2',
              descripcion: 'Mano de obra',
              tipoProducto: 'SERVICIO',
              cantidad: 1,
              base: 100,
              igv: 18,
              total: 118,
            },
          ],
        },
      ],
      observaciones: [],
    });
    await fixture.whenStable();
    fixture.componentInstance.periodo = '2026-12';
    fixture.componentInstance.tasaRenta = 1.5;
    fixture.componentInstance.exportar();
    expect(descargarSeleccion).toHaveBeenCalledWith(
      '/v1/admin/reportes/cierre-mensual/exportar',
      'cierre_mensual_2026-11_seleccion.xlsx',
      { claves: ['VENTA:1:2'] },
      { anio: '2026', mes: '11', tasaRenta: '1' },
    );
    expect(fixture.nativeElement.textContent).toContain('No es una declaración');
    http.verify();
  });
  it('permite elegir cada producto, muestra selección parcial y evita exportar vacío', async () => {
    const descargarSeleccion = vi.fn(() => of(undefined));
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: DescargaService, useValue: { descargarSeleccion } },
      ],
    });
    const fixture = TestBed.createComponent(CierreMensualComponent);
    const http = TestBed.inject(HttpTestingController);
    const linea = (clave: string, descripcion: string, total: number) => ({
      clave,
      descripcion,
      total,
      tipoProducto: 'SERVICIO',
      cantidad: 1,
      base: total / 1.18,
      igv: total - total / 1.18,
    });
    http
      .expectOne((r) => r.url.endsWith('/reportes/cierre-mensual'))
      .flush({
        periodo: '2026-11',
        resumen: [],
        observaciones: [],
        movimientos: [
          {
            tipo: 'VENTA',
            id: 1,
            numero: 'Venta #1',
            moneda: 'SOLES',
            total: 1180,
            detalles: [
              linea('VENTA:1:11', 'Equipo', 1062),
              linea('VENTA:1:12', 'Mano de obra', 118),
            ],
          },
          { tipo: 'COMPRA', id: 1, moneda: 'SOLES', total: 100, detalles: [] },
        ],
      });
    await fixture.whenStable();
    const c = fixture.componentInstance;
    const venta = c.datos()!.movimientos[0];
    const casilla = fixture.nativeElement.querySelector(
      'input[aria-label="Exportar Equipo de Venta #1"]',
    ) as HTMLInputElement;
    casilla.click();
    await fixture.whenStable();
    expect(c.incompleta(venta)).toBe(true);
    expect(c.marcada(venta)).toBe(false);
    expect(c.vistaPrevia().find((g) => g.tipo === 'Ventas')?.total).toBe(118);
    c.seleccionarTipo('VENTA');
    expect(c.seleccion().size).toBe(2);
    expect(c.seleccion().has('COMPRA:1')).toBe(false);
    c.cambiar(['VENTA:1:11'], false);
    c.exportar();
    expect(descargarSeleccion).toHaveBeenLastCalledWith(
      '/v1/admin/reportes/cierre-mensual/exportar',
      'cierre_mensual_2026-11_seleccion.xlsx',
      { claves: ['VENTA:1:12'] },
      { anio: '2026', mes: '11', tasaRenta: '1' },
    );
    c.cambiar(c.claves(), false);
    c.exportar();
    expect(descargarSeleccion).toHaveBeenCalledTimes(1);
    expect(c.error()).toContain('Marque al menos');
    c.consultar();
    expect(c.seleccion().size).toBe(0);
    http
      .expectOne((r) => r.url.endsWith('/reportes/cierre-mensual'))
      .flush({ periodo: '2026-11', resumen: [], movimientos: [], observaciones: [] });
    expect(c.todas()).toBe(false);
    http.verify();
  });
  it('muestra los cuadros y exporta el cierre completo con la tasa de la consulta mostrada', async () => {
    const descargar = vi.fn(() => of(undefined));
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: DescargaService, useValue: { descargar } },
      ],
    });
    const fixture = TestBed.createComponent(CierreMensualComponent);
    const http = TestBed.inject(HttpTestingController);
    const req = http.expectOne((r) => r.url.endsWith('/reportes/cierre-mensual'));
    expect(req.request.params.get('tasaRenta')).toBe('1');
    req.flush({
      periodo: '2026-11',
      tasaRentaPorcentaje: 1.5,
      resumen: [],
      movimientos: [],
      observaciones: [],
      cuadros: [
        {
          moneda: 'SOLES',
          ventasConIgv: 1180,
          comprasConIgv: 2360,
          diferenciaComercial: -1180,
          ingresosNetos: 1000,
          igvVentas: 180,
          igvCompras: 360,
          diferenciaIgv: -180,
          igvEstimadoAPagar: 0,
          saldoIgvFavor: 180,
          tasaRentaPorcentaje: 1.5,
          rentaEstimada: 15,
          totalEstimado: 15,
          estimacionParcial: true,
        },
        {
          moneda: 'DOLARES',
          ventasConIgv: 118,
          comprasConIgv: 0,
          diferenciaComercial: 118,
          ingresosNetos: 100,
          igvVentas: 18,
          igvCompras: 0,
          diferenciaIgv: 18,
          igvEstimadoAPagar: 18,
          saldoIgvFavor: 0,
          tasaRentaPorcentaje: null,
          rentaEstimada: null,
          totalEstimado: null,
          estimacionParcial: false,
        },
      ],
    });
    await fixture.whenStable();
    const texto = fixture.nativeElement.textContent;
    expect(texto).toContain('DIFERENCIA');
    expect(texto).toContain('Saldo de IGV a favor referencial');
    expect(texto).toContain('Total estimado de impuestos (parcial PEN)');
    expect(texto).toContain('conversión fiscal por documento');
    expect(fixture.nativeElement.querySelectorAll('.cuadro-comercial').length).toBe(2);
    expect(fixture.nativeElement.querySelectorAll('.cuadro-impuestos').length).toBe(2);
    fixture.componentInstance.tasaRenta = 0;
    fixture.componentInstance.periodo = '2026-12';
    fixture.componentInstance.exportar(true);
    expect(descargar).toHaveBeenCalledWith(
      '/v1/admin/reportes/cierre-mensual/exportar',
      'cierre_mensual_2026-11.xlsx',
      { anio: '2026', mes: '11', tasaRenta: '1.5' },
    );
    http.verify();
  });
  it('rechaza tasas inválidas y permite una tasa cero explícita', () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: DescargaService, useValue: {} },
      ],
    });
    const fixture = TestBed.createComponent(CierreMensualComponent);
    const http = TestBed.inject(HttpTestingController);
    http
      .expectOne((r) => r.url.endsWith('/reportes/cierre-mensual'))
      .flush({ periodo: '2026-11', resumen: [], movimientos: [], observaciones: [] });
    for (const tasa of [-1, 100.1, NaN, 1.00001]) {
      fixture.componentInstance.tasaRenta = tasa;
      fixture.componentInstance.consultar();
      expect(fixture.componentInstance.error()).toContain('Indique una tasa');
      http.expectNone((r) => r.url.endsWith('/reportes/cierre-mensual'));
    }
    fixture.componentInstance.tasaRenta = 0;
    fixture.componentInstance.consultar();
    const req = http.expectOne((r) => r.url.endsWith('/reportes/cierre-mensual'));
    expect(req.request.params.get('tasaRenta')).toBe('0');
    req.flush({ periodo: '2026-11', resumen: [], movimientos: [], observaciones: [] });
    http.verify();
  });
});
