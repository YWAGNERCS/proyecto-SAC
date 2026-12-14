import { Component, ElementRef, HostListener, inject, input } from '@angular/core';

/** Presentación móvil compartida. Los datos y permisos siguen perteneciendo a cada pantalla. */
@Component({
  selector: 'app-tarjeta-movil',
  template: `
    <article class="tarjeta">
      <details class="detalle">
        <summary [attr.aria-label]="'Ver detalle de ' + referencia() + ', ' + titulo()">
          <span class="referencia">{{ referencia() }}@if (fecha()) { · {{ fecha() }} }</span>
          <span class="cabecera"><strong class="titulo">{{ titulo() }}</strong><span class="importe"><ng-content select="[movil-importe]" /></span></span>
          <span class="estado"><ng-content select="[movil-estado]" /><span class="indicador" aria-hidden="true">⌄</span></span>
          <span class="ayuda">Ver detalle</span>
        </summary>
        <div class="contenido"><ng-content select="[movil-detalle]" /></div>
      </details>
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
