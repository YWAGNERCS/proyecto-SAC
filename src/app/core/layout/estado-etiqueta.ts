import { Component, computed, input } from '@angular/core';
import { IconoComponent } from './icono';
import { GrupoEstado, presentarEstado } from './estado';

@Component({selector:'app-estado',imports:[IconoComponent],template:`
 <span class="badge estado-etiqueta" [class]="presentacion().clase"><app-icono [nombre]="presentacion().icono" [tamano]="12" />{{ presentacion().texto }}</span>
`,styles:`:host{display:inline-flex;max-width:100%}.estado-etiqueta{white-space:normal;text-align:left;line-height:1.45;padding:4px 9px;gap:5px;border-radius:var(--radius-pill)}.estado-etiqueta app-icono{flex:none}`})
export class EstadoEtiquetaComponent {
 readonly grupo=input.required<GrupoEstado>();readonly valor=input<string|null|undefined>();readonly dias=input<number|null>();
 readonly presentacion=computed(()=>presentarEstado(this.grupo(),this.valor(),this.dias()));
}
