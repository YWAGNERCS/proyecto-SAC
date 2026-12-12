import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { TasasDetraccionService, TasaDetraccion } from '../services/tasas-detraccion-service';
import { CatalogoDetraccionesComponent } from '../../features/ventas/tributos/catalogo-detracciones';

@Component({
  selector:'app-tasas-detraccion', imports:[FormsModule,CatalogoDetraccionesComponent],
  template:`
    <h2>Porcentajes de detracción</h2>
    <p class="muted">Configure la tasa de cada tipo de trabajo. Las cotizaciones y ventas ya registradas conservan su porcentaje.</p>
    @if(error()){<p class="alert alert-danger" role="alert">{{error()}}</p>}
    @if(mensaje()){<p class="alert alert-success" role="status">{{mensaje()}}</p>}
    @if(cargando()){<p class="en-proceso" role="status">Cargando porcentajes</p>}
    @if(tasas().length){
      <form (ngSubmit)="guardar()">
        <div class="tasas">
          @for(t of tasas();track t.clasificacion){
            <label class="tasa">
              <span><strong>{{t.nombre}}</strong><small>Código {{t.codigo}}</small>
                @if(t.tasaLegal){<small>Tasa legal de referencia: {{t.tasaLegal}}</small>}
                @if(t.regla){<small>{{t.regla}}</small>}
                @if(t.clasificacion==='CONSTRUCCION'){<small>Incluye instalación y mantenimiento de aire acondicionado que califican como construcción.</small>}
                @if(t.clasificacion==='MANTENIMIENTO_REPARACION'){<small>Otros bienes muebles; no el aire acondicionado que califica como construcción.</small>}
              </span>
              <span class="valor"><input class="form-control" type="number" min="0.01" max="100" step="0.01" required
                [name]="t.clasificacion" [(ngModel)]="t.porcentaje" [disabled]="guardando()" [attr.aria-label]="'Porcentaje de '+t.nombre"> %</span>
            </label>
          }
        </div>
        <p class="muted">Admite hasta dos decimales. Use las tasas confirmadas por el responsable contable.</p>
        <button class="btn btn-primary" type="submit" [disabled]="guardando() || !valido()" [class.en-proceso]="guardando()">
          {{guardando()?'Guardando':'Guardar porcentajes'}}
        </button>
      </form>
    } @else if(!cargando()) { <button class="btn btn-secondary" type="button" (click)="cargar()">Volver a cargar</button> }
    <details (toggle)="catalogoAbierto.set($any($event.target).open)"><summary>Consultar todos los códigos y sus reglas</summary>
      @if(catalogoAbierto()){<app-catalogo-detracciones />}
    </details>
  `,
  styles:`h2{font-size:1.1rem;margin:0 0 8px}.muted{color:var(--text-muted);line-height:1.5;font-size:.9rem}
    .tasas{margin:18px 0}.tasa{display:flex;gap:16px;align-items:center;justify-content:space-between;padding:12px 0;border-bottom:1px solid var(--border-color)}
    .tasa strong{font-size:.94rem;font-weight:500}.tasa small{display:block;color:var(--text-muted);margin-top:4px}
    .valor{display:flex;align-items:center;gap:8px;flex-shrink:0}.valor input{width:105px;text-align:right}
    @media(max-width:450px){.tasa{align-items:flex-start;flex-direction:column;gap:8px}}
  `,
})
export class TasasDetraccionComponent {
  private readonly service=inject(TasasDetraccionService);
  readonly tasas=signal<TasaDetraccion[]>([]);readonly cargando=signal(false);readonly guardando=signal(false);
  readonly error=signal('');readonly mensaje=signal('');
  readonly catalogoAbierto=signal(false);
  constructor(){this.cargar();}
  cargar(){this.cargando.set(true);this.error.set('');this.service.listar().subscribe({
    next:t=>{this.tasas.set(t.map(x=>({...x})));this.cargando.set(false);},
    error:()=>{this.error.set('No se pudieron cargar los porcentajes.');this.cargando.set(false);},
  });}
  valido(){return this.tasas().length===11 && this.tasas().every(t=>typeof t.porcentaje==='number' && Number.isFinite(t.porcentaje)
    && t.porcentaje>0 && t.porcentaje<=100 && Math.abs(t.porcentaje*100-Math.round(t.porcentaje*100))<.000001);}
  guardar(){if(this.guardando()||!this.valido())return;this.error.set('');this.mensaje.set('');this.guardando.set(true);
    this.service.guardar(this.tasas()).subscribe({next:t=>{this.tasas.set(t.map(x=>({...x})));this.guardando.set(false);this.mensaje.set('Porcentajes actualizados.');},
      error:e=>{this.guardando.set(false);this.error.set(e.error?.message||'No se pudieron guardar los porcentajes.');}});}
}
