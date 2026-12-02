import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { CoberturaOrdenComponent } from './cobertura-orden';
import { OrdenService } from './orden-service';
import { OrdenTrabajo, esFacturable } from './orden.model';

const base={id:7,estado:'REALIZADA',condicionCobro:'FACTURABLE',ventaFacturadaId:null,motivoCobertura:null} as OrdenTrabajo;
describe('Condición de cobro de órdenes',()=>{
 it('guarda una cortesía con motivo y devuelve la orden actualizada',async()=>{
  const resultado={...base,condicionCobro:'CORTESIA',motivoCobertura:'Atención asumida por JD',coberturaPor:'lucy'} as OrdenTrabajo;
  const cobertura=vi.fn(()=>of(resultado));
  TestBed.configureTestingModule({providers:[{provide:OrdenService,useValue:{cobertura}}]});
  const f=TestBed.createComponent(CoberturaOrdenComponent);f.componentRef.setInput('orden',base);await f.whenStable();
  let emitida:OrdenTrabajo|undefined;f.componentInstance.actualizada.subscribe(o=>emitida=o);
  const raiz=f.nativeElement as HTMLElement;
  (raiz.querySelector('button') as HTMLButtonElement).click();await f.whenStable();
  const select=raiz.querySelector('select') as HTMLSelectElement;select.value='CORTESIA';select.dispatchEvent(new Event('change'));await f.whenStable();
  const form=raiz.querySelector('form')!;form.dispatchEvent(new Event('submit',{bubbles:true,cancelable:true}));await f.whenStable();
  expect(cobertura).not.toHaveBeenCalled();expect(raiz.textContent).toContain('Explique la cobertura');
  const motivo=raiz.querySelector('textarea') as HTMLTextAreaElement;motivo.value='  Atención asumida por JD  ';motivo.dispatchEvent(new Event('input'));
  form.dispatchEvent(new Event('submit',{bubbles:true,cancelable:true}));await f.whenStable();
  expect(cobertura).toHaveBeenCalledWith(7,'CORTESIA','Atención asumida por JD');expect(emitida).toEqual(resultado);
 });
 it('muestra sin deuda una garantía y protege las órdenes ya facturadas',async()=>{
  TestBed.configureTestingModule({providers:[{provide:OrdenService,useValue:{}}]});
  const f=TestBed.createComponent(CoberturaOrdenComponent);f.componentRef.setInput('orden',{...base,condicionCobro:'GARANTIA',motivoCobertura:'Reparación cubierta'});await f.whenStable();
  expect(f.nativeElement.textContent).toContain('no genera una venta ni una deuda nueva');
  expect(f.nativeElement.textContent).toContain('Garantía');
  f.componentRef.setInput('orden',{...base,ventaFacturadaId:15});await f.whenStable();
  expect(f.nativeElement.textContent).not.toContain('Cambiar condición');
 });
 it('solo ofrece facturar las atenciones con cobro, con compatibilidad para órdenes anteriores',()=>{
  expect(esFacturable({condicionCobro:'GARANTIA'})).toBe(false);
  expect(esFacturable({condicionCobro:'CORTESIA'})).toBe(false);
  expect(esFacturable({condicionCobro:'INCLUIDO'})).toBe(false);
  expect(esFacturable({condicionCobro:'FACTURABLE'})).toBe(true);
  expect(esFacturable({})).toBe(true);
 });
});
