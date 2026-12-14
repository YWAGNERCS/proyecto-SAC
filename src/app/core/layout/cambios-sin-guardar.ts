import { Directive, HostListener, input } from '@angular/core';
import { CanDeactivateFn } from '@angular/router';

export interface FormularioConCambios { hayCambiosSinGuardar(): boolean }

export function confirmarSalidaConCambios(pendiente: boolean): boolean {
  return !pendiente || window.confirm('Hay cambios sin guardar. ¿Quieres salir y descartarlos?');
}

/** Lo usan los enlaces Volver/Cancelar, el menú y el botón Atrás del navegador. */
export const cambiosSinGuardarGuard: CanDeactivateFn<FormularioConCambios> = componente =>
  confirmarSalidaConCambios(componente.hayCambiosSinGuardar());

/** Al recargar o cerrar la pestaña se muestra el aviso nativo del navegador. */
@Directive({ selector: '[appCambiosSinGuardar]' })
export class CambiosSinGuardarDirective {
  readonly pendiente = input.required<boolean>({ alias: 'appCambiosSinGuardar' });
  @HostListener('window:beforeunload', ['$event'])
  antesDeSalir(event: BeforeUnloadEvent) {
    if (this.pendiente()) { event.preventDefault(); event.returnValue = ''; }
  }
}
