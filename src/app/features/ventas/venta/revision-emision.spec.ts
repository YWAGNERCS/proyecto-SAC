import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RevisionEmision, RevisionEmisionComponent } from './revision-emision';

const datos:RevisionEmision={cliente:'Cliente de prueba',documentoCliente:'20998000140',comprobante:'Factura',ambiente:'BETA',
  moneda:'SOLES',total:2950,pago:'Crédito a 30 días',productos:[{nombre:'Mantenimiento',cantidad:1,precio:2500,descuento:0}],
  porcentaje:12,deposito:354,neto:2596,notas:[]};
describe('Revisión final de emisión',()=>{
  it('al registrar una venta explica que todavía no se emitirá el comprobante',async()=>{
    TestBed.configureTestingModule({providers:[provideRouter([])]});const f=TestBed.createComponent(RevisionEmisionComponent);
    f.componentRef.setInput('datos',datos);f.componentRef.setInput('soloRegistro',true);await f.whenStable();
    expect(f.nativeElement.textContent).toContain('Solo se guardará la venta');expect(f.componentInstance.textoConfirmar()).toBe('Confirmar y guardar venta');
    expect(f.nativeElement.textContent).not.toContain('Se enviará al servicio de pruebas');
  });
  it('identifica beta y solo confirma con la acción explícita',async()=>{
    TestBed.configureTestingModule({providers:[provideRouter([])]});
    const f=TestBed.createComponent(RevisionEmisionComponent);
    f.componentRef.setInput('datos',datos);const confirmar=vi.fn();f.componentInstance.confirmado.subscribe(confirmar);
    await f.whenStable();
    expect(f.nativeElement.textContent).toContain('no tiene validez tributaria');
    expect(f.nativeElement.textContent).toContain('354.00');
    expect(confirmar).not.toHaveBeenCalled();
    (f.nativeElement.querySelector('.btn-primary') as HTMLButtonElement).click();
    expect(confirmar).toHaveBeenCalledOnce();
    f.componentRef.setInput('ocupado',true);await f.whenStable();
    expect((f.nativeElement.querySelector('.btn-primary') as HTMLButtonElement).disabled).toBe(true);
  });
  it('distingue producción y bloquea la repetición si el resultado es incierto',async()=>{
    TestBed.configureTestingModule({providers:[provideRouter([])]});
    const f=TestBed.createComponent(RevisionEmisionComponent);
    f.componentRef.setInput('datos',{...datos,ambiente:'PRODUCCION'});await f.whenStable();
    expect(f.nativeElement.textContent).toContain('Emisión real');
    expect(f.componentInstance.textoConfirmar()).toBe('Confirmar y enviar a SUNAT');
    f.componentRef.setInput('incierto',true);await f.whenStable();
    expect((f.nativeElement.querySelector('.btn-primary') as HTMLButtonElement).disabled).toBe(true);
    expect(f.nativeElement.textContent).toContain('Revisar ventas registradas');
  });
});
