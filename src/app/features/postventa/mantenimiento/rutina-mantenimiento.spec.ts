import { TestBed } from '@angular/core/testing';
import { RutinaMantenimientoComponent } from './rutina-mantenimiento';

describe('Visitas acordadas con el cliente',()=>{
  it('propone cuatro visitas editables y solo programa al confirmar',async()=>{
    const f=TestBed.createComponent(RutinaMantenimientoComponent);
    f.componentRef.setInput('fechaVenta','2026-12-09');await f.whenStable();
    const cambio=vi.fn();f.componentInstance.rutina.subscribe(cambio);
    const botones=()=>Array.from(f.nativeElement.querySelectorAll('button')) as HTMLButtonElement[];
    botones()[0].click();await f.whenStable();
    const cantidad=f.nativeElement.querySelector('input[type=number]') as HTMLInputElement;
    expect(cantidad.value).toBe('4');
    expect(botones().find(b=>b.textContent?.includes('Programar visitas'))?.disabled).toBe(false);
    expect(f.componentInstance.rutina()).toBeNull();expect(cambio).not.toHaveBeenCalled();
    cantidad.value='2';cantidad.dispatchEvent(new Event('input',{bubbles:true}));await f.whenStable();
    botones().find(b=>b.textContent?.includes('Programar visitas'))!.click();await f.whenStable();
    expect(f.componentInstance.rutina()).toEqual({frecuenciaMeses:3,visitas:2,primeraVisita:'2027-03-09'});
    expect(cambio).toHaveBeenCalledOnce();
    botones().find(b=>b.textContent?.includes('Cambiar'))!.click();await f.whenStable();
    botones().find(b=>b.textContent?.includes('Cancelar'))!.click();await f.whenStable();
    expect(cambio).toHaveBeenCalledOnce();
    botones().find(b=>b.textContent?.includes('Quitar programación'))!.click();await f.whenStable();
    expect(f.componentInstance.rutina()).toBeNull();f.destroy();
  });
});
