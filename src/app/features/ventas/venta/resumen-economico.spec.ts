import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of,throwError } from 'rxjs';
import { ResumenEconomicoComponent } from './resumen-economico';
import { ResumenEconomicoService, ResumenEconomico } from './resumen-economico-service';

const ejemplo:ResumenEconomico={ventaId:491,clienteId:1,moneda:'SOLES',importeOriginal:2139.34,creditoDevoluciones:15.34,ajusteAnulacion:0,importeVigente:2124,pagosAplicados:2139.34,dineroRecibidoJD:2139.34,deduccionesRegistradas:0,reembolsosRealizados:0,reembolsosPendientes:15.34,dineroNetoJD:2139.34,saldoVenta:0,saldoPorCobrarJD:0,deduccionesPendientes:0,contadoDeclarado:true,desgloseDisponible:true};
describe('Resumen económico de la venta',()=>{
 it('muestra solo las tres cifras principales y deja cerrado el desglose',async()=>{
  TestBed.configureTestingModule({providers:[provideRouter([]),{provide:ResumenEconomicoService,useValue:{obtener:()=>of({...ejemplo,creditoDevoluciones:0,reembolsosPendientes:0,importeVigente:2139.34})}}]});
  const f=TestBed.createComponent(ResumenEconomicoComponent);f.componentRef.setInput('ventaId',491);await f.whenStable();
  const raiz=f.nativeElement as HTMLElement;
  expect(raiz.querySelectorAll('.economia-principal>div').length).toBe(3);
  expect(raiz.querySelector('.economia-principal')?.textContent).toContain('Saldo pendiente');
  const detalles=raiz.querySelector('details')!;expect(detalles.open).toBe(false);
  expect(detalles.querySelector('summary')?.textContent).toBe('Ver detalle económico');
  expect(detalles.textContent).toContain('Dinero ya reembolsado');
 });
 it('distingue la reducción de la venta del dinero que aún falta reembolsar',async()=>{
  const obtener=vi.fn(()=>of(ejemplo));
  TestBed.configureTestingModule({providers:[provideRouter([]),{provide:ResumenEconomicoService,useValue:{obtener}}]});
  const f=TestBed.createComponent(ResumenEconomicoComponent);f.componentRef.setInput('ventaId',491);await f.whenStable();
  const raiz=f.nativeElement as HTMLElement;
  expect(obtener).toHaveBeenCalledWith(491);
  expect(raiz.textContent).toContain('Dinero pendiente de devolver');
  expect(raiz.textContent).toContain('15.34');expect(raiz.textContent).toContain('2,124.00');expect(raiz.textContent).toContain('2,139.34');
  expect(raiz.textContent).toContain('no significa que el reembolso esté realizado');
  expect(raiz.querySelector('a')?.getAttribute('href')).toContain('/cobranza?vista=DEVOLUCIONES');
  expect(raiz.textContent).toContain('Pago de contado declarado');
 });
 it('permite actualizar tras un error sin mostrar ceros que aparenten datos reales',async()=>{
  const obtener=vi.fn().mockReturnValueOnce(throwError(()=>new Error('Sin conexión'))).mockReturnValue(of(ejemplo));
  TestBed.configureTestingModule({providers:[provideRouter([]),{provide:ResumenEconomicoService,useValue:{obtener}}]});
  const f=TestBed.createComponent(ResumenEconomicoComponent);f.componentRef.setInput('ventaId',491);await f.whenStable();
  const raiz=f.nativeElement as HTMLElement;
  expect(raiz.querySelector('[role="alert"]')).not.toBeNull();expect(raiz.querySelector('.economia-grid')).toBeNull();
  Array.from(raiz.querySelectorAll('button')).find(b=>b.textContent?.includes('Reintentar resumen'))!.click();await f.whenStable();
  expect(raiz.querySelector('.economia-grid')).not.toBeNull();expect(obtener).toHaveBeenCalledTimes(2);
 });
 it('muestra la constancia pendiente aunque el pago directo se declare al contado',async()=>{
  TestBed.configureTestingModule({providers:[provideRouter([]),{provide:ResumenEconomicoService,useValue:{obtener:()=>of({...ejemplo,
   importeOriginal:4851.81,importeVigente:4851.81,pagosAplicados:4657.81,dineroRecibidoJD:4657.81,dineroNetoJD:4657.81,
   deduccionesRegistradas:0,deduccionesPendientes:194,saldoVenta:194,saldoPorCobrarJD:0,reembolsosPendientes:0})}}]});
  const f=TestBed.createComponent(ResumenEconomicoComponent);f.componentRef.setInput('ventaId',61);await f.whenStable();
  expect(f.nativeElement.textContent).toContain('Pendiente de acreditar: S/ 194.00');
  expect(f.nativeElement.textContent).toContain('4,657.81');
  expect(f.nativeElement.textContent).not.toContain('Sin desglose');
  expect(f.nativeElement.querySelector('a')?.getAttribute('href')).toContain('/cobranza?clienteId=1');
 });
 it('no presenta como dinero recibido un contado con deducción sin desglose',async()=>{
  TestBed.configureTestingModule({providers:[provideRouter([]),{provide:ResumenEconomicoService,useValue:{obtener:()=>of({...ejemplo,dineroRecibidoJD:null,dineroNetoJD:null,desgloseDisponible:false})}}]});
  const f=TestBed.createComponent(ResumenEconomicoComponent);f.componentRef.setInput('ventaId',491);await f.whenStable();
  expect(f.nativeElement.textContent).toContain('Sin desglose');
  expect(f.nativeElement.textContent).toContain('No hay información suficiente para separar');
 });
});
