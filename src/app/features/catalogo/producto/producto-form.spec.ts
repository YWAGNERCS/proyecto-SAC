import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError, Subject } from 'rxjs';
import { ProductoForm } from './producto-form';
import { ProductoService } from './producto-service';
import { CategoriaService } from '../categoria/categoria-service';
import { AreaProductoService } from './area-producto-service';

describe('Nueva área desde el producto', () => {
  it('no solicita clasificación de detracción al registrar un servicio', async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([]),
      { provide: ProductoService, useValue: { estadoCatalogoPublico: () => of({habilitado:false}) } },
      { provide: CategoriaService, useValue: { listar: () => of([]) } },
      { provide: AreaProductoService, useValue: { listar: () => of([]) } },
    ] });
    const f = TestBed.createComponent(ProductoForm); await f.whenStable();
    const raiz = f.nativeElement as HTMLElement;
    const tipo = raiz.querySelector('[formControlName="tipoProducto"]') as HTMLSelectElement;
    tipo.value = 'SERVICIO'; tipo.dispatchEvent(new Event('change'));
    await f.whenStable();
    expect(raiz.querySelector('.detraccion-ayuda')).toBeNull();
    expect(raiz.querySelector('[formControlName="clasificacionDetraccion"]')).toBeNull();
  });

  it('crea y selecciona un área conservando los datos escritos del producto', async () => {
    const crear = vi.fn(() => of({ id: 9, nombre: 'Electricidad' }));
    TestBed.configureTestingModule({ providers: [provideRouter([]),
      { provide: ProductoService, useValue: { estadoCatalogoPublico: () => of({habilitado:false}) } },
      { provide: CategoriaService, useValue: { listar: () => of([]) } },
      { provide: AreaProductoService, useValue: { listar: () => of([{ id: 1, nombre: 'General' }]), crear } },
    ] });
    const f = TestBed.createComponent(ProductoForm); await f.whenStable();
    const raiz = f.nativeElement as HTMLElement;
    const nombre = raiz.querySelector('#nombre') as HTMLInputElement;
    nombre.value = 'Equipo de prueba'; nombre.dispatchEvent(new Event('input'));
    const boton = Array.from(raiz.querySelectorAll('button')).find(b => b.textContent?.includes('+ Nueva área'))!;
    boton.click(); await f.whenStable();
    const nueva = raiz.querySelector('#nuevaArea') as HTMLInputElement;
    nueva.value = '  Electricidad  '; nueva.dispatchEvent(new Event('input'));
    Array.from(raiz.querySelectorAll('button')).find(b => b.textContent?.includes('Crear y seleccionar'))!.click();
    await f.whenStable();
    expect(crear).toHaveBeenCalledWith('Electricidad');
    expect(nombre.value).toBe('Equipo de prueba');
    const select = raiz.querySelector('#areaProducto') as HTMLSelectElement;
    expect(select.selectedOptions[0].textContent?.trim()).toBe('Electricidad');
    expect(raiz.querySelector('#nuevaArea')).toBeNull();
  });
  it('muestra el error de creación sin enviar el producto ni perder el nombre del área', async () => {
    const crearProducto = vi.fn();
    TestBed.configureTestingModule({ providers: [provideRouter([]),
      { provide: ProductoService, useValue: { crear: crearProducto, estadoCatalogoPublico: () => of({habilitado:false}) } },
      { provide: CategoriaService, useValue: { listar: () => of([]) } },
      { provide: AreaProductoService, useValue: { listar: () => of([]), crear: () => throwError(() => ({ error: { message: 'Ya existe un área con ese nombre.' } })) } },
    ] });
    const f = TestBed.createComponent(ProductoForm); await f.whenStable();
    const raiz = f.nativeElement as HTMLElement;
    Array.from(raiz.querySelectorAll('button')).find(b => b.textContent?.includes('+ Nueva área'))!.click(); await f.whenStable();
    const nueva = raiz.querySelector('#nuevaArea') as HTMLInputElement;
    nueva.value = 'General'; nueva.dispatchEvent(new Event('input'));
    Array.from(raiz.querySelectorAll('button')).find(b => b.textContent?.includes('Crear y seleccionar'))!.click(); await f.whenStable();
    expect(raiz.textContent).toContain('Ya existe un área con ese nombre.');
    expect(nueva.value).toBe('General'); expect(crearProducto).not.toHaveBeenCalled();
  });
});

describe('Equipos por pedido o de almacén', () => {
 it('envía el modo de existencias y oculta la publicación cuando está desactivada', async () => {
  const crear=vi.fn(()=>new Subject());
  TestBed.configureTestingModule({providers:[provideRouter([]),
   {provide:ProductoService,useValue:{crear,estadoCatalogoPublico:()=>of({habilitado:false})}},
   {provide:CategoriaService,useValue:{listar:()=>of([{id:1,nombre:'Aires split'}])}},
   {provide:AreaProductoService,useValue:{listar:()=>of([{id:1,nombre:'Climatización'}])}}
  ]});
  const f=TestBed.createComponent(ProductoForm);await f.whenStable();
  const c=f.componentInstance;c['form'].patchValue({nombre:'Aire almacenado',categoriaId:1,areaId:1,tipoProducto:'EQUIPO',costoBase:100,controlStock:true,stockActual:4});
  await f.whenStable();
  expect(f.nativeElement.querySelector('#stockActual')).not.toBeNull();
  expect(f.nativeElement.querySelector('[formControlName="visibleEnCatalogo"]')).toBeNull();
  c.guardar();expect(crear).toHaveBeenCalledWith(expect.objectContaining({controlStock:true,stockActual:4,visibleEnCatalogo:false}));f.destroy();
 });
});
