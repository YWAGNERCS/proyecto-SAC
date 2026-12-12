import { Component, computed, inject, input, model, signal } from '@angular/core';
import { ClasificacionDetraccion, OTRAS_CLASIFICACIONES } from '../../catalogo/producto/producto.model';
import { CatalogoDetraccionesComponent } from './catalogo-detracciones';
import { TasasDetraccionService, TasaDetraccion } from '../../../core/services/tasas-detraccion-service';
export type TrabajoContratado='SOLO_BIENES'|'INSTALACION'|'VENTA_CON_INSTALACION_ACCESORIA'|'MANTENIMIENTO_AIRE_ACONDICIONADO'|'MANTENIMIENTO'|'ALQUILER'|'OTRO_SERVICIO';
let siguienteSelector=0;
@Component({selector:'app-selector-detraccion',imports:[CatalogoDetraccionesComponent],template:`
 <fieldset [disabled]="deshabilitado()">
  <legend>¿Qué incluye esta venta?</legend>
  <p class="ayuda">Elija lo que el cliente contrata. El sistema calcula la detracción según el trabajo, el cliente y el importe.</p>
  <div class="opciones" role="group" aria-label="Trabajo contratado">
   @for(o of opciones;track o.valor){<button type="button" [class.elegida]="trabajoElegido(o.valor) && disponible(o.valor)" [attr.aria-pressed]="trabajoElegido(o.valor) && disponible(o.valor)"
    [disabled]="o.valor==='SOLO_BIENES'?hayServicios()===true:hayServicios()===false" (click)="elegirTrabajo(o.valor)"><strong>{{o.nombre}}</strong><small>{{o.detalle}}</small></button>}
  </div>
  @if(hayServicios()===true && trabajoContratado()==='SOLO_BIENES'){<p class="error" role="alert">Hay un servicio en el detalle. Indique si es instalación, mantenimiento, alquiler u otro trabajo.</p>}
  @if(hayServicios()===false && trabajoContratado()!=='SOLO_BIENES'){<p class="error" role="alert">El detalle no incluye el trabajo elegido. Si vende solo el equipo, elija «Solo equipo o materiales».</p>}
  @if(esInstalacion()){
   <fieldset class="clasificacion-opciones"><legend>¿Qué se acordó con el cliente?</legend>
    @for(o of opcionesInstalacion;track o.valor){
     <label class="clasificacion-opcion" [class.elegida]="(clasificacion()??'')===o.valor">
      <input type="radio" [name]="grupoClasificacion" [value]="o.valor" [checked]="(clasificacion()??'')===o.valor" [disabled]="o.valor==='NO_SUJETO' && hayEquipos()===false" (change)="confirmarClase(o.valor,false)">
      <span><strong>{{o.nombre}}</strong><small>{{o.detalle}}</small></span>
     </label>
    }
   </fieldset>
   <p class="ayuda">Si la venta del equipo y el servicio son operaciones independientes, emítalas por separado cuando tengan distinto tratamiento de detracción. Agregar una línea de instalación no decide el tratamiento de toda la venta.</p>
   @if(!clasificacion()){<p class="error" role="alert">Falta confirmar cómo se contrató la instalación. Revise la cotización aceptada o el contrato antes de continuar.</p>}
   @if(trabajoContratado()==='VENTA_CON_INSTALACION_ACCESORIA' && hayEquipos()===false){<p class="error" role="alert">Esta opción requiere vender un equipo. Si solo se contrata la instalación, revise la opción de instalación integral.</p>}
  }
  @if(trabajoContratado()==='OTRO_SERVICIO'){
   <fieldset class="clasificacion-opciones"><legend>Clasificación confirmada para este trabajo</legend>
    <label>Buscar otro servicio <input type="search" [value]="busquedaOtros()" (input)="busquedaOtros.set($any($event.target).value)" placeholder="Código o nombre del servicio"></label>
    @for(o of otrosFiltrados();track o.valor){
     <label class="clasificacion-opcion" [class.elegida]="(clasificacion()??'')===o.valor">
      <input type="radio" [name]="grupoClasificacion" [value]="o.valor" [checked]="(clasificacion()??'')===o.valor" (change)="confirmarClase(o.valor,true)">
      <span><strong>{{o.nombre}}</strong><small>{{o.detalle}}</small></span>
     </label>
    }
   </fieldset><p class="ayuda">Use la clasificación revisada para este contrato; no elija solo por el porcentaje.</p>
  }
  @if(cargando()){<p class="ayuda" role="status">Cargando porcentajes configurados…</p>}
  @if(errorTasas()){<p class="error" role="alert">{{errorTasas()}} <button type="button" (click)="cargarTasas()">Reintentar</button></p>}
  @if(valido()){
   @if(!seleccion()){
    @if(trabajoContratado()==='VENTA_CON_INSTALACION_ACCESORIA'){<p class="resultado" role="status">Venta de equipo nuevo con instalación complementaria: sin detracción por la venta, siempre que la instalación sea realmente accesoria. Esta elección confirma cómo se contrató la operación; no convierte un servicio independiente en una venta.</p>}
    @else{<p class="resultado" role="status">Solo equipo o materiales del catálogo de JD: sin detracción de servicios. El aire acondicionado por sí solo no requiere añadir instalación ni mantenimiento.</p>}
   }
   @else {
    <p class="resultado" role="status">{{nombreTrabajo()}}: porcentaje configurado {{porcentaje(clasificacion()!)}} %. Se aplicará solo si el cliente, el comprobante y el importe cumplen las condiciones; el resumen mostrará el resultado.</p>
    @if(clasificacion()===clasificacionPactada() && porcentajePactado()!=null){<p class="ayuda">Se conserva el porcentaje guardado en esta cotización.</p>}
    <details><summary>Ver clasificación tributaria</summary><p>{{oficial()}}</p></details>
   }
  }
  <details (toggle)="catalogoAbierto.set($any($event.target).open)"><summary>Consultar todos los códigos y sus reglas</summary>
   @if(catalogoAbierto()){<app-catalogo-detracciones />}
  </details>
 </fieldset>`,styles:`:host{display:block;margin:18px 0}fieldset{border:0;padding:0;margin:0;min-width:0}legend{font-size:1rem;font-weight:600;margin-bottom:8px}
 .opciones{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:10px;margin-top:12px}button{padding:14px;text-align:left;border:1px solid var(--border-color);border-radius:var(--radius-sm);background:var(--surface);color:var(--text-main);cursor:pointer;font:inherit;min-width:0}
 button strong,button small{display:block}button small{color:var(--text-muted);font-size:.8rem;margin-top:6px;line-height:1.4}button.elegida,.clasificacion-opcion.elegida{background:var(--primary-light);border-color:var(--primary)}button:disabled{opacity:.5;cursor:not-allowed}button:focus-visible{outline:2px solid var(--primary);outline-offset:3px}
 .clasificacion-opciones{margin-top:18px}.clasificacion-opciones legend{font-size:.94rem;font-weight:500;line-height:1.5}
 .clasificacion-opcion{display:flex;align-items:flex-start;gap:10px;padding:12px 14px;margin-top:8px;border:1px solid var(--border-color);border-radius:var(--radius-sm);cursor:pointer}
 .clasificacion-opcion input{flex:0 0 18px;width:18px;height:18px;margin:3px 0 0;accent-color:var(--primary)}
 .clasificacion-opcion span{min-width:0;white-space:normal;overflow-wrap:anywhere;line-height:1.5}
 .clasificacion-opcion strong,.clasificacion-opcion small{display:block}.clasificacion-opcion strong{font-size:.9rem}.clasificacion-opcion small{margin-top:4px;font-size:.84rem;color:var(--text-muted)}
 .clasificacion-opcion:focus-within{outline:2px solid var(--primary);outline-offset:2px}
 .ayuda,.error,.resultado,details{font-size:.88rem;line-height:1.5;margin:10px 0}.ayuda{color:var(--text-muted)}.error{color:var(--danger,#c32929)}.resultado{padding:14px;background:var(--primary-light);border-radius:var(--radius-sm)}label{display:block;margin-top:16px}select{margin-top:8px;width:100%}summary{cursor:pointer;color:var(--primary)}@media(max-width:550px){.opciones{grid-template-columns:1fr}}`
})
export class SelectorDetraccionComponent {
 readonly grupoClasificacion='clasificacion-contrato-'+siguienteSelector++;
 readonly opcionesInstalacion=[
  {valor:'',nombre:'Todavía no está confirmado',detalle:'Revise cómo se contrató el trabajo antes de continuar.'},
  {valor:'CONSTRUCCION',nombre:'Instalación integral de aire acondicionado en un local',detalle:'El cliente contrata instalar el sistema. Los equipos y materiales incluidos forman parte de ese trabajo. Categoría: construcción, código 030.'},
  {valor:'NO_SUJETO',nombre:'Venta de equipo nuevo con instalación complementaria',detalle:'Confirmado: el cliente compra el equipo y la instalación es accesoria a esa venta. No es una instalación contratada de forma independiente.'}
 ];
 readonly opcionesOtros=[
  {valor:'',nombre:'Pendiente de confirmar',detalle:'Falta revisar la clasificación del trabajo.'},
  {valor:'OTROS_SERVICIOS_EMPRESARIALES',nombre:'Ingeniería, asesoría o limpieza de locales',detalle:'Clasificación confirmada: código 022.'},
  {valor:'DEMAS_SERVICIOS',nombre:'Demás servicios gravados con IGV',detalle:'Clasificación confirmada: código 037.'}
  ,{valor:'INTERMEDIACION_LABORAL',nombre:'012 · Intermediación laboral y tercerización',detalle:'Dotación de personal y supuestos de la norma; no cualquier subcontratación.'}
  ,{valor:'MOVIMIENTO_CARGA',nombre:'021 · Movimiento de carga',detalle:'Carga y descarga. Si se factura junto al transporte terrestre, revisar código 027; no elegir esta opción.'}
  ,{valor:'COMISION_MERCANTIL',nombre:'024 · Comisión mercantil',detalle:'Intermediación mercantil comprendida en la norma.'}
  ,{valor:'FABRICACION_ENCARGO',nombre:'025 · Fabricación de bienes por encargo',detalle:'Revisar entrega de materias primas por el cliente y exclusiones.'}
  ,{valor:'TRANSPORTE_PERSONAS',nombre:'026 · Transporte de personas (Anexo 3)',detalle:'No corresponde al transporte público por carretera del código 028.'}
  ,{valor:'BENEFICIO_MINERALES',nombre:'044 · Beneficio de minerales metálicos',detalle:'Procesamiento comprendido en la norma; no venta de minerales.'}
 ];
 readonly busquedaOtros=signal('');readonly catalogoAbierto=signal(false);
 readonly otrosFiltrados=computed(()=>{const q=this.busquedaOtros().normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase().trim();return this.opcionesOtros.filter(o=>o.valor===''||o.valor===this.clasificacion()||(o.nombre+' '+o.detalle).normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase().includes(q));});
 readonly clasificacion=model<ClasificacionDetraccion|null>('NO_SUJETO');
 readonly trabajoContratado=model<TrabajoContratado>('SOLO_BIENES');
 readonly hayServicios=input<boolean|null>(null);readonly hayEquipos=input<boolean|null>(null);readonly deshabilitado=input(false);
 readonly esInstalacion=computed(()=>['INSTALACION','VENTA_CON_INSTALACION_ACCESORIA'].includes(this.trabajoContratado()));
 readonly clasificacionPactada=input<ClasificacionDetraccion|null>(null);readonly porcentajePactado=input<number|null>(null);
 readonly seleccion=computed(()=>this.clasificacion()!=='NO_SUJETO');
 readonly valido=computed(()=>{
  const trabajo=this.trabajoContratado(),clase=this.clasificacion();
  if(this.hayServicios()!==null && (trabajo==='SOLO_BIENES')===this.hayServicios())return false;
  if(trabajo==='VENTA_CON_INSTALACION_ACCESORIA' && this.hayEquipos()===false)return false;
  const permitidas:Record<TrabajoContratado,ClasificacionDetraccion[]>={SOLO_BIENES:['NO_SUJETO'],VENTA_CON_INSTALACION_ACCESORIA:['NO_SUJETO'],MANTENIMIENTO_AIRE_ACONDICIONADO:['CONSTRUCCION'],MANTENIMIENTO:['MANTENIMIENTO_REPARACION'],ALQUILER:['ARRENDAMIENTO'],INSTALACION:['CONSTRUCCION'],OTRO_SERVICIO:OTRAS_CLASIFICACIONES};
  return clase!==null&&permitidas[trabajo].includes(clase)&&(clase==='NO_SUJETO'||this.tasaNumerica(clase)!==null);
 });
 readonly opciones:{valor:TrabajoContratado;nombre:string;detalle:string}[]=[
  {valor:'SOLO_BIENES',nombre:'Solo equipo o materiales',detalle:'No se contrata instalación ni otro servicio.'},
  {valor:'INSTALACION',nombre:'Equipo con instalación / solo instalación',detalle:'Distinga una instalación integral de una venta con instalación complementaria.'},
  {valor:'MANTENIMIENTO_AIRE_ACONDICIONADO',nombre:'Mantenimiento de aire acondicionado',detalle:'Revisión, limpieza o reparación de sistemas de aire acondicionado instalados en un local. Categoría: construcción.'},
  {valor:'MANTENIMIENTO',nombre:'Reparación o mantenimiento de otros equipos',detalle:'Bienes muebles, por ejemplo una refrigeradora independiente. No corresponde al mantenimiento de aire acondicionado clasificado como construcción.'},
  {valor:'ALQUILER',nombre:'Alquiler de equipo',detalle:'Uso temporal; el cliente no compra el equipo.'},
  {valor:'OTRO_SERVICIO',nombre:'Otro trabajo contratado',detalle:'Requiere la clasificación revisada de la operación.'}
 ];
 private readonly service=inject(TasasDetraccionService);private readonly tasas=signal<TasaDetraccion[]>([]);
 readonly cargando=signal(false);readonly errorTasas=signal('');constructor(){this.cargarTasas();}
 cargarTasas(){this.cargando.set(true);this.errorTasas.set('');this.service.listar().subscribe({next:t=>{this.tasas.set(t);this.cargando.set(false);},error:()=>{this.cargando.set(false);this.errorTasas.set('No se pudieron cargar los porcentajes configurados.');}});}
 private tasaNumerica(clase:ClasificacionDetraccion){return clase===this.clasificacionPactada()&&this.porcentajePactado()!=null?this.porcentajePactado():this.tasas().find(t=>t.clasificacion===clase)?.porcentaje??null;}
 porcentaje(clase:ClasificacionDetraccion){const tasa=this.tasaNumerica(clase);return tasa==null?'—':Number(tasa).toLocaleString('es-PE',{maximumFractionDigits:2});}
 elegirTrabajo(trabajo:TrabajoContratado){
  if(this.deshabilitado()||(trabajo==='SOLO_BIENES'?this.hayServicios()===true:this.hayServicios()===false))return;
  this.trabajoContratado.set(trabajo);
  this.clasificacion.set(trabajo==='SOLO_BIENES'?'NO_SUJETO':trabajo==='MANTENIMIENTO_AIRE_ACONDICIONADO'?'CONSTRUCCION':trabajo==='MANTENIMIENTO'?'MANTENIMIENTO_REPARACION':trabajo==='ALQUILER'?'ARRENDAMIENTO':null);
 }
 confirmarClase(valor:string,otro:boolean){
  if(this.deshabilitado())return;
  if(!otro){
   if(valor==='NO_SUJETO' && this.hayEquipos()===false)return;
   this.trabajoContratado.set(valor==='NO_SUJETO'?'VENTA_CON_INSTALACION_ACCESORIA':'INSTALACION');
  }
  const permitidas:string[]=otro?OTRAS_CLASIFICACIONES:['CONSTRUCCION','NO_SUJETO'];
  this.clasificacion.set(permitidas.includes(valor)?valor as ClasificacionDetraccion:null);
 }
 trabajoElegido(trabajo:TrabajoContratado){return trabajo===this.trabajoContratado()||(trabajo==='INSTALACION'&&this.esInstalacion());}
 nombreTrabajo(){return this.esInstalacion()?'Instalación integral de aire acondicionado':this.trabajoContratado()==='OTRO_SERVICIO'?this.opcionesOtros.find(o=>o.valor===this.clasificacion())?.nombre??'Otro trabajo contratado':this.opciones.find(o=>o.valor===this.trabajoContratado())?.nombre??'';}
 disponible(trabajo:TrabajoContratado){return trabajo==='SOLO_BIENES'?this.hayServicios()!==true:this.hayServicios()!==false;}
 oficial(){const c=this.clasificacion();const dato=this.tasas().find(t=>t.clasificacion===c);return dato?`Código ${dato.codigo} · ${this.porcentaje(c!)} %`:'';}
}
