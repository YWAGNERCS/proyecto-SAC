import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { proveedorTasasDetraccion,tasasPrueba } from '../../../core/services/tasas-detraccion.testing';
import { TasasDetraccionService } from '../../../core/services/tasas-detraccion-service';
import { SelectorDetraccionComponent } from './selector-detraccion';
beforeEach(()=>TestBed.configureTestingModule({providers:[proveedorTasasDetraccion]}));
describe('Asistente del trabajo contratado',()=>{
 it('busca y confirma un código adicional sin cambiarlo al filtrar y rechaza códigos especiales',async()=>{
  const f=TestBed.createComponent(SelectorDetraccionComponent);f.componentRef.setInput('hayServicios',true);await f.whenStable();
  f.componentInstance.elegirTrabajo('OTRO_SERVICIO');await f.whenStable();
  const buscar=f.nativeElement.querySelector('input[type=search]') as HTMLInputElement;
  buscar.value='044';buscar.dispatchEvent(new Event('input'));await f.whenStable();
  expect(f.nativeElement.querySelector('input[value=MOVIMIENTO_CARGA]')).toBeNull();
  (f.nativeElement.querySelector('input[value=BENEFICIO_MINERALES]') as HTMLInputElement).click();await f.whenStable();
  expect(f.componentInstance.valido()).toBe(true);expect(f.nativeElement.textContent).toContain('Código 044');
  buscar.value='021';buscar.dispatchEvent(new Event('input'));await f.whenStable();
  expect(f.nativeElement.querySelector('input[value=BENEFICIO_MINERALES]')).not.toBeNull();
  expect(f.componentInstance.clasificacion()).toBe('BENEFICIO_MINERALES');
  f.componentInstance.confirmarClase('027',true);expect(f.componentInstance.valido()).toBe(false);
 });
 it('solo equipo continúa sin inventar un servicio ni ofrecer una tasa',async()=>{
  const f=TestBed.createComponent(SelectorDetraccionComponent);f.componentRef.setInput('hayServicios',false);await f.whenStable();
  expect(f.componentInstance.valido()).toBe(true);expect(f.componentInstance.clasificacion()).toBe('NO_SUJETO');
  expect(f.nativeElement.textContent).toContain('El aire acondicionado por sí solo');
  expect(f.nativeElement.querySelector('select')).toBeNull();
  expect((f.nativeElement.querySelectorAll('.opciones button')[1] as HTMLButtonElement).disabled).toBe(true);
 });
 it('añadir cualquier servicio no habilita construcción y exige confirmar el contrato de instalación',async()=>{
  const f=TestBed.createComponent(SelectorDetraccionComponent);f.componentRef.setInput('hayServicios',true);await f.whenStable();
  expect(f.componentInstance.valido()).toBe(false);
  f.componentInstance.elegirTrabajo('INSTALACION');await f.whenStable();
  expect(f.componentInstance.clasificacion()).toBeNull();expect(f.componentInstance.valido()).toBe(false);
  expect(f.nativeElement.textContent).toContain('Falta confirmar cómo se contrató');
  const construccion=f.nativeElement.querySelector('input[value=CONSTRUCCION]') as HTMLInputElement;
  construccion.click();await f.whenStable();
  expect(f.nativeElement.textContent).toContain('Venta de equipo nuevo con instalación complementaria');
  expect(f.componentInstance.valido()).toBe(true);expect(f.componentInstance.porcentaje('CONSTRUCCION')).toBe('4');
  f.componentInstance.elegirTrabajo('MANTENIMIENTO');await f.whenStable();
  expect(f.componentInstance.clasificacion()).toBe('MANTENIMIENTO_REPARACION');
  expect(f.nativeElement.querySelector('select')).toBeNull();
  f.componentRef.setInput('clasificacion','CONSTRUCCION');await f.whenStable();expect(f.componentInstance.valido()).toBe(false);
 });
 it('usa configuración y respeta el porcentaje previamente cotizado al confirmar de nuevo',async()=>{
  const tasas=tasasPrueba();tasas.find(t=>t.clasificacion==='CONSTRUCCION')!.porcentaje=6;
  TestBed.overrideProvider(TasasDetraccionService,{useValue:{listar:()=>of(tasas)}});
  const f=TestBed.createComponent(SelectorDetraccionComponent);await f.whenStable();
  f.componentInstance.elegirTrabajo('INSTALACION');f.componentRef.setInput('clasificacion','CONSTRUCCION');await f.whenStable();
  expect(f.componentInstance.porcentaje('CONSTRUCCION')).toBe('6');
  f.componentRef.setInput('clasificacionPactada','CONSTRUCCION');f.componentRef.setInput('porcentajePactado',4);await f.whenStable();
  expect(f.componentInstance.porcentaje('CONSTRUCCION')).toBe('4');expect(f.nativeElement.textContent).toContain('Se conserva el porcentaje guardado');
 });
 it('distingue códigos de otros servicios y no los habilita sin confirmación',async()=>{
  const f=TestBed.createComponent(SelectorDetraccionComponent);await f.whenStable();f.componentInstance.elegirTrabajo('OTRO_SERVICIO');await f.whenStable();
  expect(f.componentInstance.valido()).toBe(false);
  (f.nativeElement.querySelector('input[value=OTROS_SERVICIOS_EMPRESARIALES]') as HTMLInputElement).click();await f.whenStable();expect(f.nativeElement.textContent).toContain('Código 022');
  (f.nativeElement.querySelector('input[value=DEMAS_SERVICIOS]') as HTMLInputElement).click();await f.whenStable();expect(f.nativeElement.textContent).toContain('Código 037');
 });
 it('aire acondicionado usa construcción y otros equipos mantienen su categoría propia',async()=>{
  const f=TestBed.createComponent(SelectorDetraccionComponent);f.componentRef.setInput('hayServicios',true);await f.whenStable();
  f.componentRef.setInput('clasificacionPactada','MANTENIMIENTO_REPARACION');f.componentRef.setInput('porcentajePactado',12);
  f.componentInstance.elegirTrabajo('MANTENIMIENTO_AIRE_ACONDICIONADO');await f.whenStable();
  expect(f.componentInstance.valido()).toBe(true);expect(f.componentInstance.clasificacion()).toBe('CONSTRUCCION');
  expect(f.componentInstance.porcentaje('CONSTRUCCION')).toBe('4');expect(f.nativeElement.textContent).toContain('Código 030');
  expect(f.nativeElement.textContent).not.toContain('Se conserva el porcentaje guardado');
  f.componentInstance.elegirTrabajo('MANTENIMIENTO');await f.whenStable();
  expect(f.componentInstance.clasificacion()).toBe('MANTENIMIENTO_REPARACION');expect(f.componentInstance.porcentaje('MANTENIMIENTO_REPARACION')).toBe('12');
 });
 it('venta con instalación accesoria se confirma expresamente y no aplica detracción a toda la venta',async()=>{
  const f=TestBed.createComponent(SelectorDetraccionComponent);f.componentRef.setInput('hayServicios',true);f.componentRef.setInput('hayEquipos',true);await f.whenStable();
  f.componentInstance.elegirTrabajo('INSTALACION');await f.whenStable();expect(f.componentInstance.valido()).toBe(false);
  (f.nativeElement.querySelector('input[value=NO_SUJETO]') as HTMLInputElement).click();await f.whenStable();
  expect(f.componentInstance.trabajoContratado()).toBe('VENTA_CON_INSTALACION_ACCESORIA');
  expect(f.componentInstance.clasificacion()).toBe('NO_SUJETO');expect(f.componentInstance.seleccion()).toBe(false);expect(f.componentInstance.valido()).toBe(true);
  expect(f.nativeElement.textContent).toContain('sin detracción por la venta');
  expect(f.nativeElement.textContent).toContain('operaciones independientes');
  f.componentRef.setInput('hayEquipos',false);await f.whenStable();expect(f.componentInstance.valido()).toBe(false);
  expect(f.nativeElement.textContent).toContain('Esta opción requiere vender un equipo');
 });
 it('una instalación sola no puede declararse venta de equipo para evitar la detracción',async()=>{
  const f=TestBed.createComponent(SelectorDetraccionComponent);f.componentRef.setInput('hayServicios',true);f.componentRef.setInput('hayEquipos',false);await f.whenStable();
  f.componentInstance.elegirTrabajo('INSTALACION');await f.whenStable();
  expect((f.nativeElement.querySelector('input[value=NO_SUJETO]') as HTMLInputElement).disabled).toBe(true);
  f.componentInstance.confirmarClase('NO_SUJETO',false);expect(f.componentInstance.clasificacion()).toBeNull();
  f.componentInstance.confirmarClase('DEMAS_SERVICIOS',false);await f.whenStable();expect(f.componentInstance.valido()).toBe(false);
 });
});
