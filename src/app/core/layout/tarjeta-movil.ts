import { Component, ElementRef, HostListener, inject, input, signal } from '@angular/core';

let secuenciaDetalle = 0;

/** Presentación móvil compartida. Los datos y permisos siguen perteneciendo a cada pantalla. */
@Component({
  selector: 'app-tarjeta-movil',
  template: `
    <article class="tarjeta">
      <div class="resumen">
          <span class="referencia">{{ referencia() }}@if (fecha()) { · {{ fecha() }} }</span>
          <span class="cabecera"><strong class="titulo">{{ titulo() }}</strong><span class="importe"><ng-content select="[movil-importe]" /></span></span>
          <span class="estado"><ng-content select="[movil-estado]" /></span>
      </div>
      <button type="button" class="boton-detalle" (click)="detalleAbierto.update(alternar)"
              [attr.aria-expanded]="detalleAbierto()" [attr.aria-controls]="idDetalle"
              [attr.aria-label]="(detalleAbierto() ? 'Ocultar detalle de ' : 'Ver detalle de ') + referencia()">
        {{ detalleAbierto() ? 'Ocultar detalle' : 'Ver detalle' }}
        <svg viewBox="0 0 24 24" aria-hidden="true" [class.abierto]="detalleAbierto()"><path d="m6 9 6 6 6-6" /></svg>
      </button>
      <div class="contenido" [id]="idDetalle" [hidden]="!detalleAbierto()"><ng-content select="[movil-detalle]" /></div>
      <footer>
        <ng-content select="[movil-principal]" />
        @if (tieneAcciones()) { <details class="otras-acciones" name="acciones-tarjetas-movil">
          <summary [attr.aria-label]="'Más acciones para ' + referencia()" title="Más acciones">⋮</summary>
          <div class="acciones"><ng-content select="[movil-acciones]" /></div>
        </details> }
      </footer>
    </article>`,
  styleUrl: './tarjeta-movil.css',
})
export class TarjetaMovilComponent {
  readonly titulo = input.required<string>();
  readonly referencia = input.required<string>();
  readonly fecha = input<string | null | undefined>();
  readonly tieneAcciones = input(true);
  readonly detalleAbierto = signal(false);
  readonly idDetalle = 'detalle-tarjeta-' + ++secuenciaDetalle;
  readonly alternar = (abierto: boolean) => !abierto;
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  @HostListener('document:click', ['$event'])
  cerrarFuera(event: MouseEvent) {
    if (!this.host.nativeElement.contains(event.target as Node)) this.cerrarAcciones();
  }

  @HostListener('keydown.escape', ['$event'])
  escape(event: Event) {
    const menu = this.host.nativeElement.querySelector<HTMLDetailsElement>('.otras-acciones[open]');
    if (menu) { this.cerrarAcciones(); menu.querySelector<HTMLElement>('summary')?.focus(); event.stopPropagation(); }
  }

  private cerrarAcciones() {
    const menu = this.host.nativeElement.querySelector<HTMLDetailsElement>('.otras-acciones');
    if (menu) menu.open = false;
  }
}
