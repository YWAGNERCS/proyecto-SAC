import { Component, computed, inject, signal } from '@angular/core';
import { FichaDetraccion, TasasDetraccionService } from '../../../core/services/tasas-detraccion-service';

@Component({selector:'app-catalogo-detracciones',template:`
  <h3>Consultar códigos de detracción</h3>
  <p>Busque por código o nombre. Los habituales de JD aparecen primero. Revisado el 12/12/2026.</p>
  <label>Buscar código o actividad
    <input type="search" [value]="busqueda()" (input)="busqueda.set($any($event.target).value)" placeholder="Ejemplo: 030, transporte, madera">
  </label>
  @if(cargando()){<p role="status">Cargando catálogo…</p>}
  @if(error()){<p role="alert">No se pudo cargar el catálogo. <button type="button" (click)="cargar()">Reintentar</button></p>}
  <div class="resultados" aria-label="Códigos de detracción">
    @for(f of resultados();track f.codigo){
      <article>
        <strong>{{f.codigo}} · {{f.nombre}}</strong>
        <span>{{f.tasaLegal}} · {{f.grupo}}</span>
        <small>{{f.habitualJD?'Habitual de JD':f.habilitado?'Disponible en Otro trabajo contratado':'Solo consulta'}}</small>
        <p>{{f.regla}}</p>
        @if(f.pendiente){<p class="pendiente">{{f.pendiente}}</p>}
        <a [href]="f.fuente" target="_blank" rel="noopener noreferrer">Ver regla en SUNAT</a>
      </article>
    } @empty { @if(!cargando()&&!error()){<p>No hay coincidencias.</p>} }
  </div>
  <p>Las tasas legales de esta consulta se distinguen de los porcentajes configurados. Los códigos retirados no se ofrecen para nuevas ventas. No incluye el régimen separado de la Ley 30737.</p>
`,styles:`:host{display:block;margin:14px 0}h3{font-size:1rem}p,label,article{font-size:.88rem;line-height:1.5}label{display:block}input{display:block;width:100%;box-sizing:border-box;margin:8px 0 14px;padding:12px;border:1px solid var(--border-color);border-radius:var(--radius-sm);background:var(--surface);color:var(--text-main)}.resultados{max-height:420px;overflow-y:auto;overscroll-behavior:contain}article{padding:14px;border-bottom:1px solid var(--border-color)}article strong,article span,article small{display:block;overflow-wrap:anywhere}article small{color:var(--primary);margin-top:4px}.pendiente{color:var(--text-muted)}a{color:var(--primary)}`})
export class CatalogoDetraccionesComponent {
  private readonly service=inject(TasasDetraccionService);
  readonly fichas=signal<FichaDetraccion[]>([]);readonly busqueda=signal('');
  readonly cargando=signal(false);readonly error=signal(false);
  readonly resultados=computed(()=>{const q=normalizar(this.busqueda());return this.fichas().filter(f=>normalizar(f.codigo+' '+f.nombre+' '+f.grupo).includes(q));});
  constructor(){this.cargar();}
  cargar(){this.cargando.set(true);this.error.set(false);this.service.catalogo().subscribe({next:r=>{this.fichas.set(r);this.cargando.set(false);},error:()=>{this.error.set(true);this.cargando.set(false);}});}
}
function normalizar(s:string){return s.normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase().trim();}
