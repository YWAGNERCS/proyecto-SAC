import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { ProductoService } from '../../catalogo/producto/producto-service';
import { ImportarVentas, RevisionVentasAnteriores } from './importar-ventas';

describe('Importar ventas anteriores', () => {
  const revision: RevisionVentasAnteriores = { huella: 'revision-1', valida: true, documentos: [{ clave: 'F099-00000001', archivo: 'ventas.xlsx', origen: 'EXCEL', tipo: 'FACTURA', fecha: '2024-01-10', documentoCliente: '20987654321', cliente: 'Cliente histórico', clienteNuevo: true,
    moneda: 'USD', tipoCambio: 3.8, base: 100, igv: 18, total: 118, tipoDeduccion: 'NINGUNA', deduccion: 0, depositoPEN: null, cobradoJD: 70, fechaCobro: '2024-01-20', medioPago: 'TRANSFERENCIA', vencimiento: '2024-02-10', pendienteJD: 48,
    lineas: [{ nombre: 'Nombre original', cantidad: 1, precio: 100, base: 100, productoId: 5, productoAsociado: 'Equipo del catálogo' }], errores: [] }] };
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
      { provide: ProductoService, useValue: { listarTodos: () => of([{ id: 5, nombre: 'Equipo del catálogo' }]) } },
    ] }); http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  async function preparar() {
    const fixture = TestBed.createComponent(ImportarVentas); const p = fixture.componentInstance; p.abrir();
    p.archivos = [new File(['datos'], 'ventas.xlsx')]; await fixture.whenStable(); return { fixture, p };
  }
  it('revisar no importa y confirmar reutiliza exactamente las opciones revisadas sin doble envío', async () => {
    const { fixture, p } = await preparar(); const importado = vi.fn(); p.importado.subscribe(importado);
    p.confirmar(); http.expectNone(r => r.url.endsWith('/confirmar'));
    p.revisar(); http.expectOne(r => r.url.endsWith('/revisar')).flush(revision); await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('Nombre original'); expect(fixture.nativeElement.textContent).toContain('se creará el cliente');
    expect(fixture.nativeElement.textContent).toContain('48.00'); http.expectNone(r => r.url.endsWith('/confirmar'));
    p.confirmar(); p.confirmar(); const solicitud = http.expectOne(r => r.url.endsWith('/confirmar'));
    expect(solicitud.request.body.get('opciones')).toBe('[]'); expect(solicitud.request.body.get('huella')).toBe('revision-1');
    solicitud.flush({ ventas: 1, ids: [20] }); expect(importado).toHaveBeenCalledWith(1); expect(p.revision()).toBeNull();
    await fixture.whenStable(); expect(fixture.nativeElement.querySelector('a[href="/ventas/20"]')).not.toBeNull();
  });
  it('cambiar el pago exige otra revisión antes de confirmar', async () => {
    const { p } = await preparar(); p.revisar(); http.expectOne(r => r.url.endsWith('/revisar')).flush(revision);
    p.ajustes[0].cobradoJD = 50; p.cambiado(); p.confirmar(); http.expectNone(r => r.url.endsWith('/confirmar'));
    p.revisar(); const revisar = http.expectOne(r => r.url.endsWith('/revisar')); const opciones = revisar.request.body.get('opciones');
    expect(JSON.parse(opciones)[0].cobradoJD).toBe(50); revisar.flush({ ...revision, huella: 'revision-2' });
    p.confirmar(); const confirmar = http.expectOne(r => r.url.endsWith('/confirmar')); expect(confirmar.request.body.get('opciones')).toBe(opciones); expect(confirmar.request.body.get('huella')).toBe('revision-2'); confirmar.flush({ ventas: 1, ids: [21] });
  });
  it('errores o respuesta incierta impiden confirmar otra vez', async () => {
    const { p } = await preparar(); p.revisar(); http.expectOne(r => r.url.endsWith('/revisar')).flush({ ...revision, valida: false });
    p.confirmar(); http.expectNone(r => r.url.endsWith('/confirmar'));
    p.revisar(); http.expectOne(r => r.url.endsWith('/revisar')).flush(revision); p.confirmar();
    http.expectOne(r => r.url.endsWith('/confirmar')).error(new ProgressEvent('error')); p.confirmar(); http.expectNone(r => r.url.endsWith('/confirmar'));
    expect(p.incierto()).toBe(true); expect(p.error()).toContain('Revise las ventas');
  });
  it('cambiar archivos borra las asociaciones y no permite mezclar Excel con XML', async () => {
    const { p } = await preparar(); p.revision.set(revision);
    p.seleccionar({ target: { files: [new File(['a'], 'venta.xml'), new File(['b'], 'ventas.xlsx')] } } as unknown as Event);
    expect(p.archivos).toHaveLength(0); expect(p.revision()).toBeNull(); expect(p.error()).toContain('solo Excel');
  });
  it('muestra los pagos separados del Excel y conserva su total como solo lectura', async () => {
    const { fixture, p } = await preparar(); p.revisar();
    http.expectOne(r => r.url.endsWith('/revisar')).flush({ ...revision, documentos: [{ ...revision.documentos[0],
      fechaCobro: null, medioPago: null, pagos: [{ fecha: '2024-01-20', importe: 20, medio: 'TRANSFERENCIA' }, { fecha: '2024-01-25', importe: 50, medio: 'DEPOSITO' }],
    }] });
    await fixture.whenStable();
    const importe = fixture.nativeElement.querySelector('#pagoAnterior0') as HTMLInputElement;
    expect(importe.readOnly).toBe(true); expect(fixture.nativeElement.textContent).toContain('2024-01-25');
    expect(fixture.nativeElement.querySelector('#fechaPagoAnterior0')).toBeNull();
  });
  it('actualiza el error de cada asociación al seleccionar o quitar un producto sin ocultar otros errores', async () => {
    const { fixture, p } = await preparar(); p.revisar();
    const documento = revision.documentos[0];
    http.expectOne(r => r.url.endsWith('/revisar')).flush({ ...revision, valida: false, documentos: [{ ...documento,
      lineas: [
        { ...documento.lineas[0], productoId: null, productoAsociado: null },
        { ...documento.lineas[0], nombre: 'Accesorios originales', productoId: null, productoAsociado: null },
      ], errores: [
        'Línea 1: asocie «Nombre original» a un producto del catálogo.',
        'Línea 2: asocie «Accesorios originales» a un producto del catálogo.',
        'El total no coincide con las líneas más IGV 18 %.',
      ],
    }] });
    await fixture.whenStable();
    const selectores = fixture.nativeElement.querySelectorAll('select[aria-label]') as NodeListOf<HTMLSelectElement>;
    const faltantes = () => fixture.nativeElement.querySelectorAll('select[aria-invalid="true"]').length;
    expect(faltantes()).toBe(2);
    selectores[0].value = selectores[0].options[1].value;
    selectores[0].dispatchEvent(new Event('change')); await fixture.whenStable();
    expect(p.ajustes[0].productos[0]).toBe(5); expect(faltantes()).toBe(1);
    expect(selectores[0].parentElement?.textContent).not.toContain('Seleccione un producto del catálogo para esta fila.');
    expect(fixture.nativeElement.textContent).not.toContain('Línea 1: asocie');
    expect(fixture.nativeElement.textContent).toContain('El total no coincide');
    selectores[1].value = selectores[1].options[1].value;
    selectores[1].dispatchEvent(new Event('change')); await fixture.whenStable();
    expect(faltantes()).toBe(0);
    expect(fixture.nativeElement.textContent).not.toContain('Seleccione un producto del catálogo para esta fila.');
    p.confirmar(); http.expectNone(r => r.url.endsWith('/confirmar'));
    selectores[0].value = selectores[0].options[0].value;
    selectores[0].dispatchEvent(new Event('change')); await fixture.whenStable();
    expect(faltantes()).toBe(1);
    expect(selectores[0].parentElement?.textContent).toContain('Seleccione un producto del catálogo para esta fila.');
  });
  it('resume por moneda, cuenta clientes únicos y separa pagos de las constancias pendientes', async () => {
    const { fixture, p } = await preparar(); p.revisar();
    const d = revision.documentos[0];
    http.expectOne(r => r.url.endsWith('/revisar')).flush({ ...revision, documentos: [
      { ...d, clave: 'F099-1', moneda: 'PEN', total: 2360, cobradoJD: 1000, deduccion: 0, pendienteJD: 1360 },
      { ...d, clave: 'F099-2', moneda: 'PEN', total: 1180, cobradoJD: 1038.4, deduccion: 141.6, pendienteJD: 0, tipoDeduccion: 'DETRACCION' },
      { ...d, clave: 'F099-3', moneda: 'USD', total: 590, cobradoJD: 0, deduccion: 0, pendienteJD: 590, documentoCliente: '20999999999' },
    ] }); await fixture.whenStable();
    expect(p.clientesNuevos()).toBe(2);
    expect(p.resumen()).toEqual([
      { moneda: 'PEN', ventas: 2, total: 3540, cobrado: 2038.4, pendiente: 1360, constancias: 141.6, saldo: 1501.6 },
      { moneda: 'USD', ventas: 1, total: 590, cobrado: 0, pendiente: 590, constancias: 0, saldo: 590 },
    ]);
    const resumen = () => fixture.nativeElement.querySelector('[aria-label="Resumen antes de importar"]');
    expect(resumen().textContent).toContain('Soles (PEN)'); expect(resumen().textContent).toContain('Dólares (USD)');
    expect(resumen().textContent).toContain('1,501.60');
    p.ajustes[0].cobradoJD = 1200; p.cambiado(); await fixture.whenStable();
    expect(resumen().querySelector('table')).toBeNull(); expect(resumen().textContent).toContain('Hay cambios sin validar');
    p.confirmar(); http.expectNone(r => r.url.endsWith('/confirmar'));
    p.revisar(); const req = http.expectOne(r => r.url.endsWith('/revisar'));
    req.flush({ ...revision, documentos: [{ ...d, moneda: 'PEN', total: 2360, cobradoJD: 1200, pendienteJD: 1160 }] });
    await fixture.whenStable(); expect(resumen().textContent).toContain('1,160.00');
  });
  it('no presenta un saldo desconocido como cero ni pierde decimales al sumar', async () => {
    const { p } = await preparar(); const d = revision.documentos[0];
    p.revision.set({ ...revision, valida: false, documentos: [
      { ...d, clave: 'F099-1', total: 0.1, cobradoJD: 0, pendienteJD: null, clienteNuevo: false },
      { ...d, clave: 'F099-2', total: 0.2, cobradoJD: null, pendienteJD: 0.2, clienteNuevo: false },
    ] });
    expect(p.resumen()[0].total).toBe(0.3); expect(p.resumen()[0].cobrado).toBeNull();
    expect(p.resumen()[0].pendiente).toBeNull(); expect(p.resumen()[0].saldo).toBeNull(); expect(p.clientesNuevos()).toBe(0);
  });
});
