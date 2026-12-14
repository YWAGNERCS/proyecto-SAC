import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { provideRouter, Router } from '@angular/router';
import { cambiosSinGuardarGuard, CambiosSinGuardarDirective } from './cambios-sin-guardar';

@Component({ imports: [ReactiveFormsModule, CambiosSinGuardarDirective], template: `<form [formGroup]="form" [appCambiosSinGuardar]="hayCambiosSinGuardar()"><input formControlName="nombre"></form>` })
class FormularioPrueba {
  readonly form = new FormGroup({ nombre: new FormControl('') });
  guardado = false;
  hayCambiosSinGuardar() { return !this.guardado && this.form.dirty; }
}
@Component({ template: '' })
class ListadoPrueba {}

describe('Salir sin perder datos del formulario', () => {
  it('permite salir de un formulario sin cambios y conserva la pantalla si se rechaza descartarlos', async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([
      {path:'editar',component:FormularioPrueba,canDeactivate:[cambiosSinGuardarGuard]},
      {path:'listado',component:ListadoPrueba},
    ])] });
    const { RouterTestingHarness } = await import('@angular/router/testing');
    const harness = await RouterTestingHarness.create('/editar');
    const formulario = harness.routeDebugElement!.componentInstance as FormularioPrueba;
    const confirmar = vi.spyOn(window,'confirm').mockReturnValue(false);
    formulario.form.controls.nombre.setValue('Datos que deben conservarse');
    formulario.form.markAsDirty();
    expect(await TestBed.inject(Router).navigateByUrl('/listado')).toBe(false);
    expect(TestBed.inject(Router).url).toBe('/editar');
    expect(formulario.form.controls.nombre.value).toBe('Datos que deben conservarse');
    expect(confirmar).toHaveBeenCalledOnce();
    confirmar.mockReturnValue(true);
    expect(await TestBed.inject(Router).navigateByUrl('/listado')).toBe(true);
    confirmar.mockClear();
    await harness.navigateByUrl('/editar');
    expect(await TestBed.inject(Router).navigateByUrl('/listado')).toBe(true);
    expect(confirmar).not.toHaveBeenCalled();
  });

  it('no avisa después de guardar y sí protege al cerrar o recargar una pestaña con cambios', async () => {
    const fixture=TestBed.createComponent(FormularioPrueba);
    fixture.componentInstance.form.markAsDirty();await fixture.whenStable();
    const pendiente=new Event('beforeunload',{cancelable:true});window.dispatchEvent(pendiente);
    expect(pendiente.defaultPrevented).toBe(true);
    fixture.componentInstance.guardado=true;fixture.detectChanges();
    const guardado=new Event('beforeunload',{cancelable:true});window.dispatchEvent(guardado);
    expect(guardado.defaultPrevented).toBe(false);
  });
});
