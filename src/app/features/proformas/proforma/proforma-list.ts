import { DialogoFocoDirective } from '../../../core/layout/dialogo-foco';
import { OrdenMovilComponent } from '../../../core/layout/orden-movil';
import { TarjetaMovilComponent } from '../../../core/layout/tarjeta-movil';
import { EstadoEtiquetaComponent } from '../../../core/layout/estado-etiqueta';
import { estadoCorreo } from './estado-correo';
import { SelectBuscableDirective } from '../../../core/layout/select-buscable';
import { Component, OnInit, inject, signal, viewChild } from '@angular/core';
import { SelectorDetraccionComponent } from '../../ventas/tributos/selector-detraccion';
import { RevisionEmisionComponent, RevisionEmision } from '../../ventas/venta/revision-emision';
import { HttpErrorResponse } from '@angular/common/http';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ProformaService } from './proforma-service';
import { ClienteService } from '../../clientes/cliente/cliente-service';
import { ResumenConversion, VentaService } from '../../ventas/venta/venta-service';
import { ProformaResponse } from './proforma.model';
import { Cliente } from '../../clientes/cliente/cliente.model';
import { IconoComponent } from '../../../core/layout/icono';
import { RutinaMantenimiento, RutinaMantenimientoComponent, resumenRutina } from '../../postventa/mantenimiento/rutina-mantenimiento';
import { PaginadorComponent } from '../../../core/layout/paginador';
import { Orden, OrdenComponent, ordenParaServidor } from '../../../core/layout/orden';
import { AuthService } from '../../../core/auth/auth.service';
import { DescargaService } from '../../../core/services/descarga-service';
import { PrecioDeLinea, textoPrecioEditado } from '../../ventas/venta/precio-editado';
import { errorFechaVenta, fechaLarga, fechaMinimaVenta, fechaParaEnviar, hoyIso } from '../../ventas/venta/fecha-venta';

@Component({
  selector: 'app-proforma-list',
  standalone: true,
  imports: [DialogoFocoDirective,OrdenMovilComponent,TarjetaMovilComponent,RevisionEmisionComponent, SelectorDetraccionComponent, EstadoEtiquetaComponent,SelectBuscableDirective, PaginadorComponent, OrdenComponent, RutinaMantenimientoComponent, IconoComponent, CommonModule, FormsModule, RouterLink],
  templateUrl: './proforma-list.html',
  styleUrl: './proforma-list.css'
})
export class ProformaListComponent implements OnInit {
  readonly revisionEmision=signal<RevisionEmision|null>(null);
  readonly resultadoIncierto=signal(false);
  private claveRevisada='';
  private idResultadoIncierto:number|null=null;
  readonly trabajoContratado=signal<import('../../ventas/tributos/selector-detraccion').TrabajoContratado>('SOLO_BIENES');
  readonly detraccionConversion = signal<import('../../catalogo/producto/producto.model').ClasificacionDetraccion | null>('NO_SUJETO');
  private revisionDetraccion = 0;
  readonly selectorDetraccion = viewChild(SelectorDetraccionComponent);
  private proformaService = inject(ProformaService);
  private clienteService = inject(ClienteService);
  private ventaService = inject(VentaService);
  private router = inject(Router);
  private auth = inject(AuthService);
  private descarga = inject(DescargaService);

  /** Fecha real de la venta al convertir (auditoría M3): administrador o permiso "Ventas con fecha pasada". */
  readonly puedeFechaPasada = () => this.auth.puede('VENTA_FECHA_PASADA');

  /** Precio editado al cotizar (auditoría M1): pasa igual a la venta. */
  textoPrecio(item: PrecioDeLinea, moneda: string): string | null {
    return textoPrecioEditado(item, moneda === 'DOLARES' ? 'US$' : 'S/', 'cotizado a');
  }
  readonly hoy = hoyIso();
  readonly fechaMinima = fechaMinimaVenta();
  fechaVenta = hoyIso();

  proformas = signal<ProformaResponse[]>([]);
  /** Columna por la que se ordena (clic en el encabezado; la ordena el servidor sobre todas las páginas). */
  orden = signal<Orden | null>(null);
  pagina = signal(0);
  tamano = signal(20);
  total = signal(0);
  totalPaginas = signal(0);
  /** Cliente del filtro (se conserva al cambiar de página y al recargar tras una acción). */
  private clienteFiltro: number | undefined;
  clientes = signal<Cliente[]>([]);
  accionEnCurso = signal<number | null>(null);

  mensaje = signal('');
  error = signal('');

  // Diálogo "Convertir en venta"
  aConvertir = signal<ProformaResponse | null>(null);
  tipoPago: 'CONTADO' | 'CREDITO' = 'CONTADO';
  usarCuotas=false;
  numeroCuotas=3;
  netoCredito: number | null = null;
  resumenConversion = signal<ResumenConversion | null>(null);
  cuotas: {vencimiento:string;monto:number}[]=[];
  generarCuotas() {
    if(this.netoCredito===null) return;
    const centimos=Math.round(this.netoCredito*100), cantidad=Math.min(36,Math.max(1,this.numeroCuotas));
    this.cuotas=Array.from({length:cantidad},(_,i)=>{
      const fecha=new Date(this.fechaVenta+'T12:00:00');fecha.setDate(fecha.getDate()+30*(i+1));
      return {vencimiento:fecha.toISOString().slice(0,10),monto:(Math.floor(centimos/cantidad)+(i===cantidad-1?centimos%cantidad:0))/100};
    });
  }
  readonly correoEnCurso=signal<number|null>(null);
  estadoCorreo=estadoCorreo;
  diasCredito = 30;
  convirtiendo = signal(false);
  /** Rutina de mantenimiento elegida en el diálogo (solo si la proforma tiene equipos). */
  rutina = signal<RutinaMantenimiento | null>(null);
  errorConversion = signal('');

  ngOnInit() {
    this.cargarProformas();
    this.cargarClientes();
  }

  /** Recarga la página actual (tras aceptar, rechazar, enviar o convertir se queda en la misma página). */
  cargarProformas() {
    this.proformaService.listarPagina(this.clienteFiltro, this.pagina(), this.tamano(), ordenParaServidor(this.orden())).subscribe({
      next: (p) => {
        this.proformas.set(p.contenido);
        this.total.set(p.total);
        this.totalPaginas.set(p.totalPaginas);
      },
    });
  }

  ordenar(o: Orden | null) {
    this.orden.set(o);
    this.pagina.set(0);
    this.cargarProformas();
  }

  irAPagina(p: number) {
    this.pagina.set(p);
    this.cargarProformas();
  }

  cambiarTamano(t: number) {
    this.tamano.set(t);
    this.pagina.set(0);
    this.cargarProformas();
  }

  cargarClientes() {
    this.clienteService.listarTodos().subscribe({
      next: (data) => this.clientes.set(data)
    });
  }

  filtrarPorCliente(event: Event) {
    const select = event.target as HTMLSelectElement;
    this.clienteFiltro = select.value ? Number(select.value) : undefined;
    this.pagina.set(0);
    this.cargarProformas();
  }

  /** Envía la proforma por correo con su PDF. */
  enviar(proforma: ProformaResponse) {
    if(this.correoEnCurso()!==null) return;
    if(proforma.enviadoCorreo && !window.confirm(`La cotización #${proforma.id} ya tiene un envío de correo registrado. ¿Deseas enviarla nuevamente al cliente?`)) return;
    const id=proforma.id;
    this.correoEnCurso.set(id);
    this.limpiarAvisos();
    this.accionEnCurso.set(id);
    this.proformaService.enviar(id, false, true).subscribe({
      next: (r) => {
        this.accionEnCurso.set(null);
        this.proformas.update(filas=>filas.map(p=>p.id===id ? {...p,enviadoCorreo:!!p.enviadoCorreo || r.correo.startsWith('ENVIADO'),ultimoEstadoCorreo:r.correo} : p));
        this.correoEnCurso.set(null);
        if (r.correo === 'ENVIADO') this.mensaje.set(r.mensaje);
        else this.error.set(r.mensaje);
        this.cargarProformas();
      },
      error: (err: HttpErrorResponse) => {this.correoEnCurso.set(null);this.fallo(err, 'No se pudo enviar la cotización.');}
    });
  }

  /** Abre el PDF de la proforma en otra pestaña para revisarlo antes de enviarlo. */
  verPdf(id: number) {
    this.limpiarAvisos();
    this.descarga.abrir(this.proformaService.rutaPdf(id)).subscribe({
      error: (err: HttpErrorResponse) => this.fallo(err, 'No se pudo abrir el PDF de la cotización.')
    });
  }

  aceptar(id: number) {
    this.limpiarAvisos();
    this.accionEnCurso.set(id);
    this.proformaService.aceptar(id).subscribe({
      next: () => {
        this.accionEnCurso.set(null);
        this.mensaje.set(`Cotización #${id} aceptada: ya puede convertirla en venta.`);
        this.cargarProformas();
      },
      error: (err: HttpErrorResponse) => this.fallo(err, 'No se pudo aceptar la cotización.')
    });
  }

  rechazar(c: ProformaResponse) {
    const cliente = c.clienteNombre || c.cliente?.nombreORazonSocial || '';
    if (!confirm(`¿Marcar la cotización #${c.id} de ${cliente} como RECHAZADA?\n\nEsta acción no se puede deshacer.`)) {
      return;
    }
    this.limpiarAvisos();
    this.accionEnCurso.set(c.id);
    this.proformaService.rechazar(c.id).subscribe({
      next: () => {
        this.accionEnCurso.set(null);
        this.mensaje.set(`Cotización #${c.id} marcada como rechazada.`);
        this.cargarProformas();
      },
      error: (err: HttpErrorResponse) => this.fallo(err, 'No se pudo rechazar la cotización.')
    });
  }

  private limpiarAvisos() {
    this.mensaje.set('');
    this.error.set('');
  }

  private fallo(err: HttpErrorResponse, porDefecto: string) {
    this.accionEnCurso.set(null);
    this.error.set(this.mensajeDeError(err) || porDefecto);
    this.cargarProformas();
  }

  abrirConversion(proforma: ProformaResponse) {
    this.resultadoIncierto.set(this.idResultadoIncierto===proforma.id);
    this.revisionEmision.set(null);
    this.usarCuotas=false;this.cuotas=[];this.netoCredito=null;
    this.resumenConversion.set(null);
    this.tipoPago = 'CONTADO';
    this.diasCredito = 30;
    this.fechaVenta = hoyIso();
    this.errorConversion.set('');
    this.rutina.set(null);
    this.aConvertir.set(proforma);
    this.trabajoContratado.set('SOLO_BIENES');
    this.detraccionConversion.set('NO_SUJETO');
    this.revisarDetraccionConversion();
  }

  cambiarDetraccion(clase: import('../../catalogo/producto/producto.model').ClasificacionDetraccion | null) {
    this.detraccionConversion.set(clase);
    this.usarCuotas=false; this.cuotas=[];
    this.revisarDetraccionConversion();
  }

  private revisarDetraccionConversion() {
    const proforma=this.aConvertir(), clase=this.detraccionConversion(), revision=++this.revisionDetraccion;
    this.resumenConversion.set(null); this.netoCredito=null; this.errorConversion.set('');
    if (!proforma || !clase) return;
    this.ventaService.netoCredito(proforma.id,clase,this.trabajoContratado()).subscribe({
      next: r => { if (this.revisionDetraccion===revision && this.aConvertir()?.id === proforma.id) { this.netoCredito=r.neto; this.resumenConversion.set(r); } },
      error: err => { if (this.revisionDetraccion===revision && this.aConvertir()?.id === proforma.id) this.errorConversion.set(err.error?.message || 'No se pudo revisar el resumen antes de convertir en venta.'); },
    });
  }

  /** La proforma tiene equipos de climatización o refrigeración: se ofrece la rutina de mantenimiento. */
  hayServiciosDetraccion(p:ProformaResponse):boolean|null{return p.items?.every(i=>i.tipoProducto!=null)?p.items.some(i=>i.tipoProducto==='SERVICIO'):null;}
  hayEquiposDetraccion(p:ProformaResponse):boolean|null{return p.items?.every(i=>i.tipoProducto!=null)?p.items.some(i=>i.tipoProducto==='EQUIPO'):null;}
  conEquipos(p: ProformaResponse): boolean {
    return !!p.items?.some((i) => i.requiereMantenimiento);
  }

  cerrarConversion() {
    if (!this.convirtiendo()) this.aConvertir.set(null);
  }

  /** El crédito corre desde la fecha de la venta (con fecha pasada, desde ese día). */
  fechaLimitePago(): string {
    const base = fechaParaEnviar(this.fechaVenta);
    const d = base ? new Date(base + 'T00:00') : new Date();
    d.setDate(d.getDate() + (this.diasCredito || 0));
    return d.toLocaleDateString('es-PE');
  }

  confirmarConversion() {
    if(this.convirtiendo()||this.resultadoIncierto())return;
    this.errorConversion.set('');
    if (this.selectorDetraccion()?.valido() === false) {
      this.errorConversion.set('Revise la opción de detracción antes de confirmar la venta.');
      return;
    }
    const proforma = this.aConvertir();
    if (!proforma) return;
    if (!this.resumenConversion()) { this.errorConversion.set('Revise los importes y la detracción antes de confirmar.'); return; }
    if (this.tipoPago === 'CREDITO' && !(this.diasCredito >= 1 && this.diasCredito <= 365)) {
      this.errorConversion.set('Los días de crédito deben estar entre 1 y 365.');
      return;
    }
    if(this.tipoPago==='CREDITO' && this.usarCuotas && (!this.cuotas.length || this.netoCredito===null || Math.round(this.cuotas.reduce((s,c)=>s+Number(c.monto),0)*100)!==Math.round(this.netoCredito*100))) { this.errorConversion.set('Las cuotas deben sumar el neto del crédito.'); return; }
    const errorFecha = this.puedeFechaPasada() ? errorFechaVenta(this.fechaVenta) : null;
    if (errorFecha) {
      this.errorConversion.set(errorFecha);
      return;
    }
    const fecha = this.puedeFechaPasada() ? fechaParaEnviar(this.fechaVenta) : null;
    const r=this.resumenConversion()!;
    this.claveRevisada=this.claveConversion();
    this.revisionEmision.set({cliente:proforma.clienteNombre||proforma.cliente?.nombreORazonSocial||'',documentoCliente:proforma.cliente?.ruc||proforma.cliente?.dni,
      comprobante:r.comprobante??'',ambiente:r.ambienteEmision??'NO_CONFIGURADO',moneda:proforma.moneda,total:r.total,
      pago:this.tipoPago==='CONTADO'?'Contado (pago directo a JD; constancia aparte)':this.usarCuotas?`Crédito en ${this.cuotas.length} cuotas`:`Crédito a ${this.diasCredito} días`,
      productos:(proforma.items??[]).map(it=>({nombre:it.productoNombre,cantidad:it.cantidad,precio:it.precioUnitario,descuento:it.descuentoPorcentaje??0})),
      porcentaje:r.porcentaje,deposito:r.depositoSoles,neto:r.neto,
      notas:[`Origen: cotización #${proforma.id}.`,...(this.usarCuotas&&this.tipoPago==='CREDITO'?this.cuotas.map((c,i)=>`Cuota ${i+1}: ${c.vencimiento} · ${c.monto}`):[]),
        this.rutina()?`Mantenimiento: ${resumenRutina(this.rutina()!)}.`:'Sin rutina de mantenimiento.',
        fecha?`Fecha de venta: ${fechaLarga(fecha)}.`:''].filter(Boolean)});
  }

  private claveConversion(){return JSON.stringify({id:this.aConvertir()?.id,pago:this.tipoPago,dias:this.diasCredito,
    fecha:this.fechaVenta,rutina:this.rutina(),trabajo:this.trabajoContratado(),clasificacion:this.detraccionConversion(),cuotas:this.usarCuotas?this.cuotas:null});}
  cerrarRevision(){if(!this.convirtiendo())this.revisionEmision.set(null);}
  confirmarEmision(){
    if(this.convirtiendo()||this.resultadoIncierto())return;
    const proforma=this.aConvertir(),revision=this.revisionEmision();
    if(!proforma||!revision)return;
    if(this.claveRevisada!==this.claveConversion()||!this.resumenConversion()){
      this.cerrarRevision();this.errorConversion.set('Los datos cambiaron. Revise nuevamente antes de emitir.');return;
    }
    const fecha=this.puedeFechaPasada()?fechaParaEnviar(this.fechaVenta):null;
    const dias=this.tipoPago==='CREDITO'?this.diasCredito:undefined;
    this.convirtiendo.set(true);
    this.errorConversion.set('');
    const rutina = this.conEquipos(proforma) ? this.rutina() : null;
    this.ventaService.convertirDesdeProforma(proforma.id, this.tipoPago, dias, rutina, fecha,
      this.usarCuotas && this.tipoPago==='CREDITO' ? this.cuotas : null,
      this.selectorDetraccion()?.seleccion() ?? null, this.detraccionConversion(),revision.ambiente,this.trabajoContratado()).subscribe({
      next: (venta) => {
        this.convirtiendo.set(false);
        this.aConvertir.set(null);
        this.revisionEmision.set(null);
        this.router.navigate(['/ventas',venta.id], {
          state: { mensaje: `Cotización #${proforma.id} convertida en la venta #${venta.id}. Revise abajo el resultado del comprobante electrónico.` }
        });
      },
      error: (err: HttpErrorResponse) => {
        this.convirtiendo.set(false);
        if(err.status===0){this.resultadoIncierto.set(true);this.idResultadoIncierto=proforma.id;}
        this.errorConversion.set(this.mensajeDeError(err));
      }
    });
  }

  private mensajeDeError(err: HttpErrorResponse): string {
    if (err.status === 0) return 'No se pudo confirmar el resultado. Revise las ventas registradas antes de repetir la operación.';
    const detalle = err.error?.message;
    if (detalle) return detalle;
    if (err.status === 409) return 'La cotización no se puede convertir (ya fue convertida, no está aceptada o falta stock).';
    if (err.status === 404) return 'La cotización ya no existe.';
    return 'No se pudo registrar la venta. Intente nuevamente.';
  }


}

