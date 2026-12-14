import { Component, computed, input, output } from '@angular/core';
import { Orden } from './orden';

@Component({
  selector: 'app-orden-movil',
  template: `<label>Ordenar
    <select class="form-select" [value]="valor()" (change)="seleccionar($event)">
      <option value="">Orden habitual</option>
      @for (op of opciones(); track op.campo) {
        <option [value]="op.campo + ':asc'">{{ op.texto }} · ascendente</option>
        <option [value]="op.campo + ':desc'">{{ op.texto }} · descendente</option>
      }
    </select>
  </label>`,
  styles: `:host{display:none}@media(max-width:760px){:host{display:block;margin:12px 14px}label{display:grid;gap:6px;font-size:.82rem;color:var(--text-muted)}select{min-height:44px}}`,
})
export class OrdenMovilComponent {
  readonly orden = input<Orden | null>(null);
  readonly opciones = input.required<readonly { campo: string; texto: string }[]>();
  readonly cambiar = output<Orden | null>();
  readonly valor = computed(() => this.orden() ? `${this.orden()!.campo}:${this.orden()!.dir}` : '');
  seleccionar(event: Event) {
    const valor = (event.target as HTMLSelectElement).value;
    if (!valor) { this.cambiar.emit(null); return; }
    const [campo, dir] = valor.split(':');
    if (this.opciones().some(o => o.campo === campo) && (dir === 'asc' || dir === 'desc')) this.cambiar.emit({ campo, dir });
  }
}
