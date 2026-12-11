import { EstadoEtiquetaComponent } from '../../../core/layout/estado-etiqueta';
import { CoberturaOrdenComponent } from './cobertura-orden';
import { SelectBuscableDirective } from '../../../core/layout/select-buscable';
import { RecordatorioServicioComponent } from './recordatorio-servicio';
import { Component, computed, inject, signal, viewChild } from '@angular/core';
import { SelectorDetraccionComponent, TrabajoContratado } from '../../ventas/tributos/selector-detraccion';
import { RevisionEmisionComponent, RevisionEmision } from '../../ventas/venta/revision-emision';
import { ClasificacionDetraccion } from '../../catalogo/producto/producto.model';
import { FacturacionRequest } from './orden.model';
import { DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { FormArray, FormBuilder, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { OrdenService } from './orden-service';
import { OrdenTrabajo, esFacturable, etiquetaCobertura, etiquetaTipo } from './orden.model';
import { AuthService } from '../../../core/auth/auth.service';
import { ProductoService } from '../../catalogo/producto/producto-service';
import { Producto, esEquipo, controlaStock, tipoProducto } from '../../catalogo/producto/producto.model';
import { FRECUENCIAS, etiquetaFrecuencia } from '../../postventa/equipo/equipo.model';
import { IconoComponent } from '../../../core/layout/icono';

type MaterialForm = FormGroup<{ productoId: FormControl<number | null>; cantidad: FormControl<number> }>;
type EquipoForm = FormGroup<{
  productoId: FormControl<number | null>;
  numeroSerie: FormControl<string>;
  ubicacion: FormControl<string>;
  mesesGarantia: FormControl<number>;
  frecuenciaMeses: FormControl<number | null>;
}>;
type ServicioForm = FormGroup<{ productoId: FormControl<number | null>; cantidad: FormControl<number> }>;

/**
 * Detalle de una orden de trabajo. Mientras está PROGRAMADA se edita, se cierra (cabecera-detalle:
 * materiales usados y, si es instalación, equipos instalados) o la cancela el administrador.
 * Ya REALIZADA, se factura la mano de obra.
 */
@Component({
  selector: 'app-orden-detalle',
  imports: [SelectorDetraccionComponent,RevisionEmisionComponent,EstadoEtiquetaComponent,CoberturaOrdenComponent,RecordatorioServicioComponent, SelectBuscableDirective, IconoComponent, ReactiveFormsModule, RouterLink, DecimalPipe],
  templateUrl: './orden-detalle.html',
})
export class OrdenDetalleComponent {
  readonly selectorDetraccion=viewChild(SelectorDetraccionComponent);
  readonly trabajoContratado=signal<TrabajoContratado>('SOLO_BIENES');
  readonly detraccion=signal<ClasificacionDetraccion|null>('NO_SUJETO');
  readonly revisionEmision=signal<RevisionEmision|null>(null);
  readonly revisandoFactura=signal(false);
  readonly resultadoIncierto=signal(false);
  private pedidoFactura:{id:number;datos:FacturacionRequest}|null=null;
  private revisionFactura=0;
  private readonly fb = inject(FormBuilder);
  private readonly ordenService = inject(OrdenService);
  private readonly productoService = inject(ProductoService);
  private readonly auth = inject(AuthService);
  /** ADMIN o asistente con el permiso SERVICIOS delegado (el backend exige lo mismo). */
  readonly puedeServicios = computed(() => this.auth.puede('SERVICIOS'));

  readonly orden = signal<OrdenTrabajo | null>(null);
  readonly tarifaContrato = computed(() => this.orden()?.tarifaContrato);
  readonly productos = signal<Producto[]>([]);
  readonly error = signal('');
  readonly mensaje = signal('');
  readonly errorDialogo = signal('');
  readonly guardando = signal(false);
  readonly dialogo = signal<'CERRAR' | 'FACTURAR' | 'CANCELAR' | null>(null);
  readonly etiquetaTipo = etiquetaTipo;
  readonly esFacturable = esFacturable;
  readonly etiquetaCobertura = etiquetaCobertura;
  readonly etiquetaFrecuencia = etiquetaFrecuencia;
  readonly frecuencias = FRECUENCIAS;
  readonly hoy = this.isoHoy();

  readonly materialesDisponibles = computed(() => this.productos().filter((p) => controlaStock(p)));
  readonly equiposCatalogo = computed(() => this.productos().filter((p) => esEquipo(p)));
  readonly servicios = computed(() => this.productos().filter((p) => tipoProducto(p) === 'SERVICIO'));

  readonly cierreForm = this.fb.nonNullable.group({
    activarRecordatorio: [false],
    frecuenciaRecordatorio: [3,[Validators.required,Validators.min(1),Validators.max(120)]],
    anticipacionRecordatorio: [3,[Validators.required,Validators.min(0),Validators.max(30)]],
    fechaRealizada: [this.hoy, Validators.required],
    trabajoRealizado: ['', [Validators.required, Validators.maxLength(1000)]],
    recibidoPor: ['', [Validators.required, Validators.maxLength(100)]],
    observaciones: ['', Validators.maxLength(500)],
    materiales: this.fb.array<MaterialForm>([]),
    equipos: this.fb.array<EquipoForm>([]),
  });

  readonly facturaForm = this.fb.nonNullable.group({
    tipoPago: ['CREDITO' as 'CONTADO' | 'CREDITO'],
    diasCredito: [30, [Validators.min(1), Validators.max(365)]],
    items: this.fb.array<ServicioForm>([]),
  });

  readonly motivo = this.fb.nonNullable.control('', [Validators.required, Validators.minLength(5), Validators.maxLength(300)]);

  get materiales(): FormArray<MaterialForm> {
    return this.cierreForm.controls.materiales;
  }

  get equipos(): FormArray<EquipoForm> {
    return this.cierreForm.controls.equipos;
  }

  get items(): FormArray<ServicioForm> {
    return this.facturaForm.controls.items;
  }

  constructor() {
    const id = Number(inject(ActivatedRoute).snapshot.paramMap.get('id'));
    this.cargar(id);
    this.productoService.listarTodos().subscribe({ next: (p) => this.productos.set(p) });
  }

  private cargar(id: number) {
    this.ordenService.obtener(id).subscribe({
      next: (o) => this.orden.set(o),
      error: (err: HttpErrorResponse) => this.error.set(err.status === 404 ? 'La orden no existe.' : 'No se pudo cargar la orden.'),
    });
  }

  // ── Cerrar ──
  abrirCerrar() {
    this.cierreForm.reset({ fechaRealizada: this.hoy, activarRecordatorio:false, frecuenciaRecordatorio:3, anticipacionRecordatorio:3 });
    this.materiales.clear();
    this.equipos.clear();
    if (this.orden()?.tipo === 'INSTALACION') this.agregarEquipo();
    this.abrir('CERRAR');
  }

  agregarMaterial() {
    this.materiales.push(this.fb.group({
      productoId: this.fb.control<number | null>(null, Validators.required),
      cantidad: this.fb.nonNullable.control(1, [Validators.required, Validators.min(1)]),
    }));
  }

  agregarEquipo() {
    this.equipos.push(this.fb.group({
      productoId: this.fb.control<number | null>(null, Validators.required),
      numeroSerie: this.fb.nonNullable.control('', Validators.maxLength(60)),
      ubicacion: this.fb.nonNullable.control('', Validators.maxLength(100)),
      mesesGarantia: this.fb.nonNullable.control(12, [Validators.required, Validators.min(0), Validators.max(120)]),
      frecuenciaMeses: this.fb.control<number | null>(3),
    }));
  }

  stockDe(productoId: number | null): number | null {
    return this.productos().find((p) => p.id === productoId)?.stockActual ?? null;
  }

  confirmarCierre() {
    const o = this.orden();
    if (!o) return;
    if (this.cierreForm.invalid) {
      this.cierreForm.markAllAsTouched();
      this.errorDialogo.set('Complete lo que se hizo, quién lo recibió, y el producto y la cantidad de cada línea.');
      return;
    }
    const v = this.cierreForm.getRawValue();
    this.enviar(this.ordenService.cerrar(o.id, {
      recordatorio: v.activarRecordatorio ? {activo:true,frecuenciaMeses:Number(v.frecuenciaRecordatorio),anticipacionDias:Number(v.anticipacionRecordatorio)} : null,
      fechaRealizada: v.fechaRealizada || null,
      trabajoRealizado: v.trabajoRealizado.trim(),
      recibidoPor: v.recibidoPor.trim(),
      observaciones: v.observaciones.trim() || null,
      materiales: v.materiales.map((m) => ({ productoId: m.productoId!, cantidad: Number(m.cantidad) })),
      equipos: v.equipos.map((e) => ({ productoId: e.productoId!, numeroSerie: e.numeroSerie.trim() || null,
        ubicacion: e.ubicacion.trim() || null, mesesGarantia: Number(e.mesesGarantia), frecuenciaMeses: e.frecuenciaMeses })),
    }), (r) => `Orden #${r.id} cerrada: ${r.materiales.length} material(es) descontado(s) del stock`
      + (r.equiposInstalados.length ? ` y ${r.equiposInstalados.length} equipo(s) registrado(s).` : '.')
      + (!esFacturable(r) ? ' Atención sin cargo adicional: no se generó una venta ni una deuda nueva.' : ''));
  }

  // ── Facturar ──
  abrirFacturar() {
    if (!this.orden() || !esFacturable(this.orden()!)) return;
    this.facturaForm.reset({ tipoPago: 'CREDITO', diasCredito: 30 });
    this.revisionFactura++;this.revisionEmision.set(null);this.pedidoFactura=null;
    this.trabajoContratado.set('SOLO_BIENES');this.detraccion.set('NO_SUJETO');
    this.totalFactura.set(0);
    this.mezclaMonedas.set(false);
    this.items.clear();
    this.agregarServicio();
    this.abrir('FACTURAR');
    if(this.resultadoIncierto())this.errorDialogo.set('La respuesta de la emisión anterior no está confirmada. Revise la venta o actualice la orden antes de emitir otra vez.');
  }

  agregarServicio() {
    this.items.push(this.fb.group({
      productoId: this.fb.control<number | null>(null, Validators.required),
      cantidad: this.fb.nonNullable.control(1, [Validators.required, Validators.min(1)]),
    }));
  }

  /**
   * Vista previa: precio sin IGV × cantidad, + 18 %, en la moneda del primer servicio (la de la venta).
   * Si se mezclan monedas solo es aproximada: el total definitivo, convertido, lo calcula el servidor.
   */
  readonly totalFactura = signal(0);
  readonly monedaFactura = signal<string>('SOLES');
  readonly mezclaMonedas = signal(false);

  recalcular() {
    const elegidos = this.items.getRawValue()
      .map((i) => ({ p: this.servicios().find((x) => x.id === i.productoId), cantidad: Number(i.cantidad) }))
      .filter((x) => x.p);
    const moneda = elegidos[0]?.p?.moneda ?? 'SOLES';
    const sub = elegidos.filter((x) => x.p!.moneda === moneda)
      .reduce((s, x) => s + Number(x.p!.precioVenta ?? 0) * x.cantidad, 0);
    this.monedaFactura.set(moneda);
    this.mezclaMonedas.set(elegidos.some((x) => x.p!.moneda !== moneda));
    this.totalFactura.set(Math.round(sub * 1.18 * 100) / 100);
  }

  confirmarFactura() {
    if(this.guardando() || this.revisandoFactura() || this.resultadoIncierto())return;
    const o = this.orden();
    if (!o) return;
    if (this.facturaForm.invalid) {
      this.facturaForm.markAllAsTouched();
      this.errorDialogo.set('Elija el servicio y la cantidad de cada línea.');
      return;
    }
    if (!esFacturable(o)) { this.errorDialogo.set('Esta atención está cubierta: no corresponde generar un cobro nuevo.'); return; }
    if(!this.selectorDetraccion()?.valido()){this.errorDialogo.set('Indique el trabajo realizado y revise su clasificación de detracción.');return;}
    const v = this.facturaForm.getRawValue();
    const pedido:FacturacionRequest={
      items: v.items.map((i) => ({ productoId: i.productoId!, cantidad: Number(i.cantidad), descuentoPorcentaje: null })),
      tipoPago: v.tipoPago,
      diasCredito: v.tipoPago === 'CREDITO' ? Number(v.diasCredito) : null,
      clasificacionDetraccion:this.detraccion(),trabajoContratado:this.trabajoContratado()
    };
    const revision=++this.revisionFactura;
    this.errorDialogo.set('');this.revisandoFactura.set(true);
    this.ordenService.resumenFacturacion(o.id,pedido).subscribe({next:r=>{
      if(revision!==this.revisionFactura || this.dialogo()!=='FACTURAR')return;
      this.revisandoFactura.set(false);
      if(!r.productos?.length){this.errorDialogo.set('No se pudo obtener el detalle revisado del comprobante. Vuelva a revisar.');return;}
      this.pedidoFactura={id:o.id,datos:{...pedido,ambienteConfirmado:r.ambienteEmision}};
      this.revisionEmision.set({cliente:o.clienteNombre,comprobante:r.comprobante,ambiente:r.ambienteEmision??'',moneda:r.moneda,total:r.total,
        pago:v.tipoPago==='CREDITO'?`Crédito a ${v.diasCredito} días`:'Contado',porcentaje:r.porcentaje,deposito:r.depositoSoles,neto:r.pagoJD,
        productos:r.productos??[],
        notas:[`Origen: orden de trabajo #${o.id}.`,r.motivoDetraccion??'',...(this.tarifaContrato()?[`Se usa el monto por visita del contrato #${this.tarifaContrato()!.contratoId}.`]:[])]});
    },error:e=>{if(revision===this.revisionFactura){this.revisandoFactura.set(false);this.errorDialogo.set(e.error?.message??'No se pudo revisar el comprobante.');}}});
  }

  cerrarRevisionFactura(){if(!this.guardando()){this.revisionEmision.set(null);this.pedidoFactura=null;}}
  confirmarEmisionFactura(){
    if(this.guardando()||this.resultadoIncierto()||!this.pedidoFactura||!this.revisionEmision())return;
    this.guardando.set(true);this.errorDialogo.set('');
    this.ordenService.facturar(this.pedidoFactura.id,this.pedidoFactura.datos).subscribe({next:r=>{
      this.guardando.set(false);this.revisionEmision.set(null);this.pedidoFactura=null;this.dialogo.set(null);this.orden.set(r);
      this.mensaje.set(`Orden #${r.id} vinculada a la venta #${r.ventaFacturadaId}.`);
    },error:(e:HttpErrorResponse)=>{this.guardando.set(false);
      if(e.status===0){this.resultadoIncierto.set(true);this.errorDialogo.set('No se pudo confirmar la respuesta. Revise la venta o actualice la orden antes de volver a emitir.');}
      else this.errorDialogo.set(e.error?.message??'No se pudo emitir el comprobante.');
    }});
  }

  // ── Cancelar ──
  abrirCancelar() {
    this.motivo.reset();
    this.abrir('CANCELAR');
  }

  confirmarCancelacion() {
    const o = this.orden();
    if (!o) return;
    if (this.motivo.invalid) {
      this.motivo.markAsTouched();
      this.errorDialogo.set('Indique el motivo (al menos 5 caracteres).');
      return;
    }
    this.enviar(this.ordenService.cancelar(o.id, this.motivo.value.trim()), (r) => `Orden #${r.id} cancelada.`);
  }

  cerrarDialogo() {
    if (!this.guardando()&&!this.revisionEmision()) {this.revisionFactura++;this.revisandoFactura.set(false);this.dialogo.set(null);}
  }

  private abrir(d: 'CERRAR' | 'FACTURAR' | 'CANCELAR') {
    this.errorDialogo.set('');
    this.mensaje.set('');
    this.dialogo.set(d);
  }

  private enviar(peticion: ReturnType<OrdenService['cerrar']>, exito: (o: OrdenTrabajo) => string) {
    this.guardando.set(true);
    this.errorDialogo.set('');
    peticion.subscribe({
      next: (o) => {
        this.guardando.set(false);
        this.dialogo.set(null);
        this.orden.set(o);
        this.mensaje.set(exito(o));
        this.productoService.listarTodos().subscribe({ next: (p) => this.productos.set(p) });
      },
      error: (err: HttpErrorResponse) => {
        this.guardando.set(false);
        const errores = err.error?.errores as Record<string, string> | undefined;
        this.errorDialogo.set(errores ? Object.values(errores).join(' · ') : err.error?.message ?? 'No se pudo completar la operación.');
      },
    });
  }

  private isoHoy(): string {
    const d = new Date();
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  }
}
