import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { CierreMensualComponent } from './cierre-mensual';
import { DescargaService } from '../../../core/services/descarga-service';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { provideRouter } from '@angular/router';
describe('Cierre mensual', () => {
  it('muestra constancias sin contarlas como dinero recibido y conserva el saldo pendiente',async()=>{
    TestBed.configureTestingModule({providers:[provideRouter([]),provideHttpClient(),provideHttpClientTesting(),{provide:DescargaService,useValue:{}}]});
    const f=TestBed.createComponent(CierreMensualComponent);const http=TestBed.inject(HttpTestingController);
    http.expectOne(r=>r.url.endsWith('/reportes/cierre-mensual')).flush({periodo:'2026-12',resumen:[],movimientos:[],observaciones:[],
      cobranza:{totales:[{moneda:'SOLES',ventas:2648.51,constancias:106,recibidoJD:0,pendienteJD:2542.51,constanciasPendientes:0,saldoPendiente:2542.51,reembolsosPendientes:0,reembolsosRealizados:0,ventasSinDesglose:0}],
       ventas:[{ventaId:22,fechaVenta:'2026-12-09',cliente:'Cliente de prueba',importes:{clienteId:9,moneda:'SOLES',importeVigente:2648.51,deduccionesRegistradas:106,dineroRecibidoJD:0,saldoPorCobrarJD:2542.51,deduccionesPendientes:0,saldoVenta:2542.51,reembolsosPendientes:0,contadoDeclarado:false}}]}});
    await f.whenStable();const raiz=f.nativeElement as HTMLElement;const cifras=raiz.querySelectorAll('.cobranza-cifras>div');
    expect(cifras.length).toBe(4);expect(cifras[1].textContent).toContain('106.00');expect(cifras[2].textContent).toContain('0.00');expect(cifras[3].textContent).toContain('2,542.51');
    expect(raiz.textContent).toContain('Incluye pagos recibidos después de ese mes');
    expect(raiz.querySelector('a[href="/cobranza?clienteId=9"]')).not.toBeNull();http.verify();f.destroy();
  });
  it('usa el cálculo fiscal revisado y guarda los saldos en el mes mostrado con su versión', async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), { provide: DescargaService, useValue: {} }] });
    const fixture = TestBed.createComponent(CierreMensualComponent);
    const http = TestBed.inject(HttpTestingController);
    const reporte = { periodo: '2026-11', tasaRentaPorcentaje: 1, resumen: [], movimientos: [], observaciones: [],
      cuadros: [{ moneda: 'SOLES', ventasConIgv: 1180, comprasConIgv: 590, diferenciaComercial: 590, totalEstimado: 100, tasaRentaPorcentaje: 1 }],
      fiscal: { documentos: {}, saldoAnterior: { periodo: '2026-11', igv: 50, renta: 3, sustento: 'Conciliado con Lucy', version: 2 }, totales: [{ moneda: 'SOLES', ingresosNetos: 1000, igvVentas: 180, creditoValidado: 60, igvAPagar: 70, rentaAPagar: 7, totalEstimado: 77, igvPendiente: 0, comprasPendientes: 0 }] }
    };
    http.expectOne(r => r.url.endsWith('/reportes/cierre-mensual')).flush(reporte);
    await fixture.whenStable(); const c = fixture.componentInstance;
    expect(c.cuadrosVista()[0].totalEstimado).toBe(77);
    expect(c.cuadrosVista()[0].ventasConIgv).toBe(1180);
    c.periodo = '2026-12'; c.guardarSaldos();
    const put = http.expectOne(r => r.method === 'PUT' && r.url.endsWith('/saldos/2026-11'));
    expect(put.request.body.version).toBe(2); put.flush({});
    const recarga = http.expectOne(r => r.url.endsWith('/reportes/cierre-mensual'));
    expect(recarga.request.params.get('mes')).toBe('11'); recarga.flush(reporte); http.verify();
  });
  it('busca compras anteriores y mantiene el formulario abierto si otra revisión cambió', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), { provide: DescargaService, useValue: {} }] });
    const c = TestBed.createComponent(CierreMensualComponent).componentInstance; const http = TestBed.inject(HttpTestingController);
    http.expectOne(r => r.url.endsWith('/reportes/cierre-mensual')).flush({ periodo: '2026-11', resumen: [], movimientos: [], observaciones: [] });
    c.origenRevision = '2026-10'; c.cargarDocumentosRevision('COMPRA:1');
    const lista = http.expectOne(r => r.url.endsWith('/revision/documentos'));
    expect(lista.request.params.get('origen')).toBe('2026-10');
    lista.flush([{ clave: 'COMPRA:1', fecha: '2026-10-05', numero: 'F001-1', tercero: 'Proveedor', moneda: 'SOLES', igv: 18, periodo: '2026-10', estadoCredito: 'PENDIENTE', creditoValidado: 0, sustento: '', version: 1 }]);
    c.periodoRevision = '2026-11'; c.validarTodoCredito(); c.sustentoRevision = 'Validado por Lucy'; c.guardarRevision();
    const put = http.expectOne(r => r.method === 'PUT'); expect(put.request.body.creditoValidado).toBe(18); expect(put.request.body.periodo).toBe('2026-11');
    put.flush({ message: 'La revisión cambió. Vuelva a cargar.' }, { status: 409, statusText: 'Conflict' });
    expect(c.documentoRevision()).not.toBeNull(); expect(c.errorRevision()).toContain('La revisión cambió'); expect(c.guardando()).toBe(false); http.verify();
  });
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
