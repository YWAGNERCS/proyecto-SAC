import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { TasasDetraccionComponent } from './tasas-detraccion';
import { TasasDetraccionService } from '../services/tasas-detraccion-service';
import { tasasPrueba } from '../services/tasas-detraccion.testing';

describe('Configuración de porcentajes de detracción',()=>{
  it('muestra cinco tasas y guarda los valores editados',async()=>{
    const guardar=vi.fn().mockImplementation(t=>of(t));
    TestBed.configureTestingModule({providers:[{provide:TasasDetraccionService,useValue:{listar:()=>of(tasasPrueba()),guardar}}]});
    const f=TestBed.createComponent(TasasDetraccionComponent);await f.whenStable();
    const inputs=f.nativeElement.querySelectorAll('input') as NodeListOf<HTMLInputElement>;
    expect(inputs.length).toBe(5);
    inputs[0].value='9.5';inputs[0].dispatchEvent(new Event('input'));await f.whenStable();
    f.componentInstance.guardar();
    expect(guardar).toHaveBeenCalledWith(expect.arrayContaining([expect.objectContaining({clasificacion:'MANTENIMIENTO_REPARACION',porcentaje:9.5})]));
    expect(f.componentInstance.mensaje()).toContain('actualizados');
    f.componentInstance.tasas()[0].porcentaje=101;f.componentInstance.guardar();
    expect(guardar).toHaveBeenCalledTimes(1);
  });
});
