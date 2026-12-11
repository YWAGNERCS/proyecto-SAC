import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { ImportarCatalogo, RevisionCatalogo } from './importar-catalogo';

describe('Importación de catálogo', () => {
  const revision: RevisionCatalogo = { huella: 'revisada', valida: true, categoriasNuevas: ['Equipos'], areasNuevas: [], costosPendientes: 1,
    filas: [{ fila: 2, nombre: 'Equipo', categoria: 'Equipos', tipo: 'EQUIPO', area: 'Climatización', moneda: 'USD', precio: 500, costo: null, errores: [] }] };
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  function preparar() {
    const f = TestBed.createComponent(ImportarCatalogo); const p = f.componentInstance;
    p.archivo = new File(['datos'], 'catalogo.xlsx'); p.abierto.set(true); return { f, p };
  }
  it('revisar no guarda y confirmar usa el archivo y huella revisados una sola vez', async () => {
    const { f, p } = preparar(); const emitido = vi.fn(); p.importado.subscribe(emitido);
    p.confirmar(); http.expectNone(r => r.url.endsWith('/confirmar'));
    p.revisar(); const req = http.expectOne(r => r.url.endsWith('/revisar'));
    expect(req.request.body.get('archivo')).toBe(p.archivo); req.flush(revision);
    await f.whenStable(); expect(f.nativeElement.textContent).toContain('USD'); expect(f.nativeElement.textContent).toContain('Pendiente');
    http.expectNone(r => r.url.endsWith('/confirmar'));
    p.confirmar(); p.confirmar(); const guardar = http.expectOne(r => r.url.endsWith('/confirmar'));
    expect(guardar.request.body.get('huella')).toBe('revisada'); guardar.flush({ creados: 1 });
    expect(emitido).toHaveBeenCalledWith(1); expect(p.revision()).toBeNull();
  });
  it('impide confirmar errores y descarta la revisión si cambia el archivo', () => {
    const { p } = preparar(); p.revision.set({ ...revision, valida: false }); p.confirmar();
    http.expectNone(r => r.url.endsWith('/confirmar'));
    p.revision.set(revision);
    p.seleccionar({ target: { files: [new File(['otro'], 'otro.xlsx')] } } as unknown as Event);
    expect(p.revision()).toBeNull(); p.confirmar(); http.expectNone(r => r.url.endsWith('/confirmar'));
  });
  it('tras perder conexión exige revisar otra vez antes de repetir la confirmación', () => {
    const { p } = preparar(); p.revision.set(revision); p.confirmar();
    http.expectOne(r => r.url.endsWith('/confirmar')).error(new ProgressEvent('error'));
    p.confirmar(); http.expectNone(r => r.url.endsWith('/confirmar'));
    expect(p.incierto()).toBe(true); expect(p.error()).toContain('Revise el catálogo');
    p.revisar(); http.expectOne(r => r.url.endsWith('/revisar')).flush({ ...revision, valida: false });
    p.confirmar(); http.expectNone(r => r.url.endsWith('/confirmar'));
  });
});
