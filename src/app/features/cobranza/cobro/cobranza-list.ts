import { DialogoFocoDirective } from '../../../core/layout/dialogo-foco';
import { OrdenMovilComponent } from '../../../core/layout/orden-movil';
import { TarjetaMovilComponent } from '../../../core/layout/tarjeta-movil';
import { EstadoEtiquetaComponent } from '../../../core/layout/estado-etiqueta';
import { SelectBuscableDirective } from '../../../core/layout/select-buscable';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  AbstractControl, FormBuilder, FormControl, FormGroup, FormsModule, ReactiveFormsModule,
  ValidationErrors, ValidatorFn, Validators,
} from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { forkJoin } from 'rxjs';
import { ActivatedRoute } from '@angular/router';
import { CobranzaService } from './cobranza-service';
import { textoRecordatorio, ResultadoRecordatorio, estadoRecordatorio } from './recordatorio-cobranza';
import { RecordatorioDialogoComponent } from './recordatorio-dialogo';
import { ResumenRecordatoriosComponent } from './resumen-recordatorios';
import { Cobro, CuentaPorCobrar, Devolucion, METODOS_PAGO, MetodoPago, MonedaCobro } from './cobranza.model';
import { AuthService } from '../../../core/auth/auth.service';
import { ClienteService } from '../../clientes/cliente/cliente-service';
import { Cliente } from '../../clientes/cliente/cliente.model';
import { IconoComponent } from '../../../core/layout/icono';
import { CamposOrden, Orden, OrdenComponent, ordenarLista } from '../../../core/layout/orden';

/** Columnas ordenables de cada tabla (con un clic en el encabezado). */
const ORDEN_CUENTAS: CamposOrden<CuentaPorCobrar> = {
  venta: (c) => c.ventaId,
  cliente: (c) => c.clienteNombre,
  vence: (c) => c.fechaLimitePago,
  cobrado: (c) => Number(c.cobrado),
  saldo: (c) => Number(c.saldo),
};
const ORDEN_COBROS: CamposOrden<Cobro> = {
  id: (c) => c.id,
  fecha: (c) => c.fecha,
  cliente: (c) => c.clienteNombre,
  metodo: (c) => c.metodoPago,
  monto: (c) => Number(c.montoTotal),
};
const ORDEN_DEVOLUCIONES: CamposOrden<Devolucion> = {
  venta: (d) => d.ventaId,
  cliente: (d) => d.clienteNombre,
  anulada: (d) => d.fechaAnulacion,
  monto: (d) => Number(d.monto),
  estado: (d) => d.estado,
};

type Vista = 'POR_COBRAR' | 'HISTORIAL' | 'DEVOLUCIONES';

/** Una línea del cobro: cuánto se abona a una venta del cliente (vacía = no se le abona). */
type AbonoForm = FormGroup<{
  ventaId: FormControl<number>;
  monto: FormControl<number | null>;
  baseRetencion: FormControl<number | null>;
}>;

/** El cobro debe abonar algo a por lo menos una de las ventas listadas. */
const alMenosUnAbono: ValidatorFn = (lineas: AbstractControl): ValidationErrors | null =>
  (lineas.value as { monto: number | null }[]).some((l) => (l.monto ?? 0) > 0) ? null : { sinAbonos: true };

/** Fecha en formato yyyy-mm-dd que no pase de hoy (el backend también lo rechaza). */
const noFutura = (hoy: string): ValidatorFn => (c: AbstractControl): ValidationErrors | null =>
  c.value && c.value > hoy ? { futura: true } : null;

@Component({
  selector: 'app-cobranza-list',
  standalone: true,
  imports: [DialogoFocoDirective,OrdenMovilComponent,TarjetaMovilComponent,ResumenRecordatoriosComponent,RecordatorioDialogoComponent,EstadoEtiquetaComponent,SelectBuscableDirective, IconoComponent, OrdenComponent, CommonModule, FormsModule, ReactiveFormsModule],
  templateUrl: './cobranza-list.html',
  styleUrls: ['./cobranza-list.css','./cobranza-recordatorios.css','./cobranza-celular.css'],
})
export class CobranzaListComponent implements OnInit {
  readonly ventaRecordatorio=signal<number|null>(null);
  readonly soloHistorialRecordatorio=signal(false);
  readonly ultimosRecordatorios=signal<Record<number,ResultadoRecordatorio[]>>({});
  readonly errorRecordatorios=signal('');
  readonly cargandoRecordatorios=signal(false);
  readonly estadoRecordatorio=estadoRecordatorio;
  private revisionRecordatorios=0;
  private fb = inject(FormBuilder);
  private cobranzaService = inject(CobranzaService);
  private clienteService = inject(ClienteService);
  private route = inject(ActivatedRoute);

  /** Registrar una devolución es solo de ADMIN (el backend lo vuelve a exigir con 403). */
  private readonly auth = inject(AuthService);
  /** ADMIN o asistente con el permiso delegado (el backend exige lo mismo). */
  readonly puedeAnularCobros = computed(() => this.auth.puede('ANULAR_COBROS'));
  readonly puedeDevolver = computed(() => this.auth.puede('DEVOLUCIONES'));
  readonly metodos = METODOS_PAGO;

  vista = signal<Vista>('POR_COBRAR');
  clienteId: number | null = null;

  // Filtros que se aplican en pantalla (sin volver a pedir al servidor)
  busqueda = signal('');
  soloVencidas = signal(false);
  tipoPendiente = signal<'TODOS' | 'PAGO_JD' | 'CONSTANCIA'>('TODOS');
  desde = signal('');
  hasta = signal('');
  metodo = signal<MetodoPago | ''>('');
  readonly busquedaHistorial = signal('');
  readonly estadoHistorial = signal('');
  clientes = signal<Cliente[]>([]);
  cuentas = signal<CuentaPorCobrar[]>([]);
  cobros = signal<Cobro[]>([]);
  devoluciones = signal<Devolucion[]>([]);
  /** Orden de cada tabla; null = el de siempre (el que manda el servidor). */
  readonly ordenCuentas = signal<Orden | null>(null);
  readonly ordenCobros = signal<Orden | null>(null);
  readonly ordenDevoluciones = signal<Orden | null>(null);
  readonly devolucionesVisibles = computed(() =>
    ordenarLista(this.devoluciones(), this.ordenDevoluciones(), ORDEN_DEVOLUCIONES));
  loading = signal(false);
  error = signal('');
  mensaje = signal('');

  /** Totales por moneda: saldo por cobrar y la parte ya vencida. */
  readonly totales = computed(() =>
    (['SOLES', 'DOLARES'] as const)
      .map((moneda) => {
        const deMoneda = this.cuentas().filter((c) => c.moneda === moneda);
        return {
          moneda,
          porCobrar: deMoneda.reduce((s, c) => s + Number(c.saldo), 0),
          pagoJD: deMoneda.reduce((s, c) => s + Number(c.netoPorCobrar), 0),
          constancias: deMoneda.reduce((s, c) => s + Number(c.deduccionPendiente), 0),
          vencido: deMoneda.filter((c) => c.diasAtraso > 0).reduce((s, c) => s + Number(c.saldo), 0),
          cantidad: deMoneda.length,
        };
      })
      .filter((t) => t.cantidad > 0),
  );

  readonly hoy = this.isoHoy();
  private readonly inicioMes = this.hoy.slice(0, 8) + '01';

  /** Cuentas por cobrar con la búsqueda (cliente, N° de venta o comprobante) y "solo vencidas". */
  readonly cuentasFiltradas = computed(() => {
    const texto = this.busqueda().trim().toLowerCase();
    const filtradas = this.cuentas().filter((c) =>
      (!this.soloVencidas() || c.diasAtraso > 0) &&
      (this.tipoPendiente() !== 'PAGO_JD' || Number(c.netoPorCobrar) > 0) &&
      (this.tipoPendiente() !== 'CONSTANCIA' || Number(c.deduccionPendiente) > 0) &&
      (!texto || c.clienteNombre.toLowerCase().includes(texto) || String(c.ventaId).includes(texto)
        || (c.comprobante ?? '').toLowerCase().includes(texto)));
    return ordenarLista(filtradas, this.ordenCuentas(), ORDEN_CUENTAS);
  });

  readonly cuentasVencidas = computed(() => this.cuentas().filter((c) => c.diasAtraso > 0).length);
  readonly cuentasPagoJD = computed(() => this.cuentas().filter((c) => Number(c.netoPorCobrar) > 0).length);
  readonly cuentasConstancia = computed(() => this.cuentas().filter((c) => Number(c.deduccionPendiente) > 0).length);

  mostrarPendientes(tipo: 'TODOS' | 'PAGO_JD' | 'CONSTANCIA', vencidas = false) {
    this.cambiarVista('POR_COBRAR');
    this.tipoPendiente.set(tipo);
    this.soloVencidas.set(vencidas);
  }

  nombreDeduccion(c: CuentaPorCobrar): string {
    return c.tipoDeduccion === 'RETENCION' ? 'retención' : 'detracción';
  }

  /** Antigüedad de saldos: cuánto se debe según los días de atraso, por moneda. */
  readonly antiguedad = computed(() => {
    const tramos = [
      { etiqueta: 'Al día', desde: -Infinity, hasta: 0 },
      { etiqueta: '1 a 30 días', desde: 1, hasta: 30 },
      { etiqueta: '31 a 60 días', desde: 31, hasta: 60 },
      { etiqueta: 'Más de 60 días', desde: 61, hasta: Infinity },
    ];
    return tramos.map((t, i) => {
      const enTramo = this.cuentas().filter((c) => c.diasAtraso >= t.desde && c.diasAtraso <= t.hasta);
      const suma = (m: MonedaCobro) => enTramo.filter((c) => c.moneda === m).reduce((s, c) => s + Number(c.saldo), 0);
      return { etiqueta: t.etiqueta, nivel: i, cantidad: enTramo.length, soles: suma('SOLES'), dolares: suma('DOLARES') };
    });
  });

  /** Lo cobrado en el mes en curso (fecha del pago), por moneda. */
  readonly cobradoMes = computed(() => {
    const delMes = this.cobros().filter((c) => c.estado !== 'ANULADO' && c.fecha >= this.inicioMes
      && c.metodoPago !== 'DETRACCION' && c.metodoPago !== 'RETENCION');
    const suma = (m: MonedaCobro) => delMes.filter((c) => c.moneda === m).reduce((s, c) => s + Number(c.montoTotal), 0);
    return { cantidad: delMes.length, soles: suma('SOLES'), dolares: suma('DOLARES') };
  });

  /** Devoluciones todavía no entregadas al cliente, por moneda. */
  readonly porDevolver = computed(() => {
    const pendientes = this.devoluciones().filter((d) => d.estado === 'PENDIENTE');
    const suma = (m: MonedaCobro) => pendientes.filter((d) => d.moneda === m).reduce((s, d) => s + Number(d.monto), 0);
    return { cantidad: pendientes.length, soles: suma('SOLES'), dolares: suma('DOLARES') };
  });

  /** Historial con el rango de fechas y el método elegidos, y su total por moneda. */
  readonly cobrosFiltrados = computed(() =>
    ordenarLista(this.cobros().filter((c) =>
      (!this.desde() || c.fecha >= this.desde()) && (!this.hasta() || c.fecha <= this.hasta())
      && (!this.metodo() || c.metodoPago === this.metodo())
      && (!this.estadoHistorial() || c.estado === this.estadoHistorial())
      && `${c.id} ${c.clienteNombre} ${c.referencia ?? ''} ${c.abonos.map(a => a.ventaId).join(' ')}`.toLowerCase().includes(this.busquedaHistorial().trim().toLowerCase())), this.ordenCobros(), ORDEN_COBROS));

  readonly totalHistorial = computed(() => {
    const suma = (m: MonedaCobro) => this.cobrosFiltrados().filter((c) => c.moneda === m && c.estado !== 'ANULADO')
      .reduce((s, c) => s + Number(c.montoTotal), 0);
    return { soles: suma('SOLES'), dolares: suma('DOLARES') };
  });

  guardando = signal(false);
  errorDialogo = signal('');

  // ── Diálogo "Registrar cobro": formulario reactivo cabecera-detalle (como VentaForm, S9) ──
  dialogo = signal<{ clienteNombre: string; clienteId: number; moneda: MonedaCobro } | null>(null);
  /** Ventas del diálogo: la posición i corresponde a la línea i del FormArray `abonos`. */
  cuentasDialogo: CuentaPorCobrar[] = [];

  readonly cobroForm = this.fb.nonNullable.group({
    fecha: [this.hoy, [Validators.required, noFutura(this.hoy)]],
    metodoPago: ['TRANSFERENCIA' as MetodoPago, [Validators.required]],
    referencia: ['', [Validators.maxLength(100)]],
    notas: ['', [Validators.maxLength(300)]],
    tipoCambioRetencion: this.fb.control<number | null>(null, [Validators.min(0.000001)]),
    abonos: this.fb.array<AbonoForm>([], [alMenosUnAbono]),
  });

  get abonos() {
    return this.cobroForm.controls.abonos;
  }

  /** Valor de las líneas como señal, para que el total se recalcule solo. */
  private readonly valorAbonos = toSignal(this.abonos.valueChanges, { initialValue: this.abonos.getRawValue() });
  readonly totalCobro = computed(() => this.valorAbonos().reduce((s, a) => s + (Number(a.monto) || 0), 0));

  // ── Diálogo "Registrar devolución" ──
  devolucionAbierta = signal<Devolucion | null>(null);

  readonly devolucionForm = this.fb.nonNullable.group({
    fecha: [this.hoy, [Validators.required, noFutura(this.hoy)]],
    metodoPago: ['TRANSFERENCIA' as MetodoPago, [Validators.required]],
    referencia: ['', [Validators.maxLength(100)]],
    notas: ['', [Validators.maxLength(300)]],
  });

  ngOnInit() {
    // Desde Ventas se llega con ?clienteId=… para ver directamente lo que debe ese cliente
    const id = Number(this.route.snapshot.queryParamMap.get('clienteId'));
    this.clienteId = id > 0 ? id : null;
    // Desde Ventas, después de anular una venta pagada, se llega con ?vista=DEVOLUCIONES
    if (this.route.snapshot.queryParamMap.get('vista') === 'DEVOLUCIONES') this.vista.set('DEVOLUCIONES');
    // Desde los avisos de la barra, con ?vencidas=1, se abre filtrado a las cuentas vencidas
    if (this.route.snapshot.queryParamMap.get('vencidas') === '1') this.soloVencidas.set(true);
    const pendiente = this.route.snapshot.queryParamMap.get('pendiente');
    if (pendiente === 'PAGO_JD' || pendiente === 'CONSTANCIA') this.tipoPendiente.set(pendiente);
    this.clienteService.listarTodos().subscribe({ next: (data: Cliente[]) => this.clientes.set(data) });
    this.cargar();
  }

  /** Las tres pestañas ya están cargadas: cambiar de pestaña no vuelve a pedir datos. */
  cambiarVista(v: Vista) {
    this.vista.set(v);
  }

  /** Carga a la vez lo por cobrar, el historial y las devoluciones (del cliente elegido o de todos). */
  cargar() {
    this.loading.set(true);
    this.error.set('');
    forkJoin({
      cuentas: this.cobranzaService.porCobrar(this.clienteId),
      cobros: this.cobranzaService.historial(this.clienteId),
      devoluciones: this.cobranzaService.devoluciones(this.clienteId),
    }).subscribe({
      next: (r) => {
        this.cuentas.set(r.cuentas);
        this.actualizarRecordatorios();
        this.cobros.set(r.cobros);
        this.devoluciones.set(r.devoluciones);
        this.loading.set(false);
      },
      error: (err: HttpErrorResponse) => {
        this.loading.set(false);
        this.error.set(this.mensajeDeError(err, 'No se pudo cargar la cobranza.'));
      },
    });
  }

  abrirRecordatorio(ventaId:number,historial=false){
    this.soloHistorialRecordatorio.set(historial);this.ventaRecordatorio.set(ventaId);
  }
  actualizarRecordatorios(){
    const revision=++this.revisionRecordatorios;
    const ids=this.cuentas().map(c=>c.ventaId);
    this.errorRecordatorios.set('');this.ultimosRecordatorios.set({});
    this.cargandoRecordatorios.set(ids.length>0);if(!ids.length)return;
    const lotes=[];for(let i=0;i<ids.length;i+=200)lotes.push(this.cobranzaService.ultimosRecordatorios(ids.slice(i,i+200)));
    forkJoin(lotes).subscribe({next:grupos=>{
      if(revision!==this.revisionRecordatorios)return;
      const porVenta:Record<number,ResultadoRecordatorio[]>={};
      for(const r of grupos.flat()){if(r.ventaId!=null)(porVenta[r.ventaId]??=[]).push(r);}
      this.ultimosRecordatorios.set(porVenta);
      this.cargandoRecordatorios.set(false);
    },error:()=>{if(revision===this.revisionRecordatorios){this.cargandoRecordatorios.set(false);this.errorRecordatorios.set('No se pudo consultar el estado de los recordatorios.');}}});
  }

  /** Saldo por cobrar (o la parte vencida) de una moneda; 0 si no hay ventas en ella. */
  totalMoneda(moneda: MonedaCobro, campo: 'porCobrar' | 'vencido' | 'pagoJD' | 'constancias'): number {
    return this.totales().find((t) => t.moneda === moneda)?.[campo] ?? 0;
  }

  limpiarFiltrosHistorial() {
    this.busquedaHistorial.set('');
    this.estadoHistorial.set('');
    this.desde.set('');
    this.hasta.set('');
    this.metodo.set('');
  }

  /** Parte de la venta ya cobrada (0 a 100), para la barra de avance. */
  avance(c: CuentaPorCobrar): number {
    return Number(c.total) > 0 ? Math.min(100, (Number(c.cobrado) / Number(c.total)) * 100) : 0;
  }

  /**
   * Enlace de WhatsApp con el recordatorio ya escrito, o null si el cliente no tiene teléfono.
   * Lo envía la persona desde su WhatsApp: el sistema no manda nada por su cuenta.
   */
  enlaceRecordatorio(c: CuentaPorCobrar): string | null {
    const telefono = (this.clientes().find((x) => x.id === c.clienteId)?.telefono ?? '').replace(/\D/g, '');
    if (telefono.length < 9) return null;
    const numero = telefono.length === 9 ? '51' + telefono : telefono;
    const texto = textoRecordatorio(c);
    return `https://wa.me/${numero}?text=${encodeURIComponent(texto)}`;
  }

  // ── Diálogo de cobro ───────────────────────────────────────

  /**
   * Abre el cobro para el cliente y la moneda de la venta elegida. Hay una línea por cada venta
   * pendiente del cliente en esa moneda; la elegida viene con su saldo completo (se puede bajar
   * para un abono parcial) y ninguna línea acepta más que su propio saldo.
   */
  abrirCobro(cuenta: CuentaPorCobrar, deduccion = false) {
    this.cobroForm.reset();
    this.abonos.clear();
    this.cuentasDialogo = this.cuentas().filter((c) => c.clienteId === cuenta.clienteId && c.moneda === cuenta.moneda);
    for (const c of this.cuentasDialogo) {
      this.abonos.push(this.fb.group({
        ventaId: this.fb.nonNullable.control(c.ventaId),
        baseRetencion: this.fb.control<number | null>(null),
        monto: this.fb.control<number | null>(
          c.ventaId !== cuenta.ventaId ? null : deduccion ? Number(c.deduccionPendiente) : Number(c.netoPorCobrar) || Number(c.saldo),
          [Validators.min(0.01), Validators.max(Number(c.saldo))]),
      }));
    }
    // Detracción o retención: el "pago" es la constancia o el comprobante que entrega el cliente
    if (deduccion) {
      this.cobroForm.controls.metodoPago.setValue(cuenta.tipoDeduccion === 'DETRACCION' ? 'DETRACCION' : 'RETENCION');
    }
    this.errorDialogo.set('');
    this.dialogo.set({ clienteNombre: cuenta.clienteNombre, clienteId: cuenta.clienteId, moneda: cuenta.moneda });
  }

  /** La retencion solo esta disponible para saldar documentos historicos que ya la tienen. */
  metodosCobro() {
    return this.cuentasDialogo.some(c => c.tipoDeduccion === 'RETENCION')
      ? [...this.metodos, { valor: 'RETENCION' as MetodoPago, etiqueta: 'Retención de documento histórico' }]
      : this.metodos;
  }

  /** Etiqueta del N° de operación según el método (constancia, comprobante o voucher). */
  etiquetaReferencia(): string {
    const m = this.cobroForm.controls.metodoPago.value;
    return m === 'DETRACCION' ? 'N° de constancia de depósito' : m === 'RETENCION' ? 'N° de comprobante de retención' : 'N° de operación (opcional)';
  }

  cerrar() {
    if (!this.guardando()) this.dialogo.set(null);
  }

  cambiarMetodo() {
    this.abonos.controls.forEach(g => g.patchValue({ monto: null, baseRetencion: null }));
  }

  calcularRetencion(i: number) {
    const g = this.abonos.at(i);
    const base = Number(g.controls.baseRetencion.value);
    g.controls.monto.setValue(base > 0 ? Math.round((base * 0.03 + Number.EPSILON) * 100) / 100 : null);
  }

  pagarTodo(i: number) {
    if (this.cobroForm.controls.metodoPago.value === 'RETENCION') {
      this.errorDialogo.set('Ingrese el importe bruto del pago que figura en el comprobante de retención.');
      return;
    }
    this.abonos.at(i).controls.monto.setValue(Number(this.cuentasDialogo[i].saldo));
  }

  confirmar() {
    const d = this.dialogo();
    if (!d) return;
    if (this.cobroForm.invalid) {
      this.cobroForm.markAllAsTouched();
      this.errorDialogo.set(this.motivoCobroInvalido());
      return;
    }
    const v = this.cobroForm.getRawValue();
    if ((v.metodoPago === 'DETRACCION' || v.metodoPago === 'RETENCION') && !v.referencia.trim()) {
      this.errorDialogo.set(v.metodoPago === 'DETRACCION'
        ? 'Indique el N° de la constancia de depósito de la detracción.'
        : 'Indique el N° del comprobante de retención.');
      return;
    }
    const abonos = v.abonos
      .filter((a) => (a.monto ?? 0) > 0)
      .map((a) => ({ ventaId: a.ventaId, monto: Math.round(Number(a.monto) * 100) / 100,
        baseRetencion: v.metodoPago === 'RETENCION' ? a.baseRetencion : null }));
    if (v.metodoPago === 'RETENCION' && abonos.some(a => !a.baseRetencion || a.baseRetencion <= 0)) {
      this.errorDialogo.set('Indique el importe bruto de cada pago sujeto a retención.');
      return;
    }
    this.guardando.set(true);
    this.errorDialogo.set('');
    this.cobranzaService.registrar({
      clienteId: d.clienteId,
      fecha: v.fecha || null,
      moneda: d.moneda,
      metodoPago: v.metodoPago,
      tipoCambioRetencion: v.metodoPago === 'RETENCION' ? v.tipoCambioRetencion : null,
      referencia: v.referencia.trim() || null,
      notas: v.notas.trim() || null,
      abonos,
    }).subscribe({
      next: (cobro) => {
        this.guardando.set(false);
        this.dialogo.set(null);
        const saldadas = abonos.filter((a) =>
          a.monto >= Number(this.cuentasDialogo.find((c) => c.ventaId === a.ventaId)!.saldo)).length;
        this.mensaje.set(`Cobro #${cobro.id} registrado: ${this.simbolo(d.moneda)} ${Number(cobro.montoTotal).toFixed(2)} de ${d.clienteNombre}`
          + (saldadas ? ` · ${saldadas} venta(s) quedaron pagadas` : ''));
        this.cargar();
      },
      error: (err: HttpErrorResponse) => {
        this.guardando.set(false);
        this.errorDialogo.set(this.mensajeDeError(err, 'No se pudo registrar el cobro.'));
      },
    });
  }

  /** El primer motivo por el que el cobro no es válido, dicho como lo entiende el usuario. */
  private motivoCobroInvalido(): string {
    const excedida = this.abonos.controls.findIndex((g) => g.controls.monto.hasError('max'));
    if (excedida >= 0) {
      const c = this.cuentasDialogo[excedida];
      return `El abono a la venta #${c.ventaId} supera su saldo (${Number(c.saldo).toFixed(2)}).`;
    }
    if (this.abonos.controls.some((g) => g.controls.monto.hasError('min'))) return 'Los montos abonados deben ser mayores que 0.';
    if (this.abonos.hasError('sinAbonos')) return 'Indique el monto abonado en al menos una venta.';
    if (this.cobroForm.controls.fecha.invalid) return 'Indique la fecha del pago (no puede ser futura).';
    return 'Revise los datos del cobro.';
  }

  // ── Anulación de un cobro (solo ADMIN; el backend lo vuelve a exigir con 403) ──
  anulacionAbierta = signal<Cobro | null>(null);
  readonly motivoAnulacion = this.fb.nonNullable.control('', [Validators.required, Validators.minLength(5), Validators.maxLength(300)]);

  abrirAnulacion(c: Cobro) {
    this.motivoAnulacion.reset();
    this.errorDialogo.set('');
    this.anulacionAbierta.set(c);
  }

  cerrarAnulacion() {
    if (!this.guardando()) this.anulacionAbierta.set(null);
  }

  confirmarAnulacion() {
    const c = this.anulacionAbierta();
    if (!c) return;
    if (this.motivoAnulacion.invalid) {
      this.motivoAnulacion.markAsTouched();
      this.errorDialogo.set('Indique el motivo de la anulación (al menos 5 caracteres).');
      return;
    }
    this.guardando.set(true);
    this.errorDialogo.set('');
    this.cobranzaService.anular(c.id, this.motivoAnulacion.value.trim()).subscribe({
      next: () => {
        this.guardando.set(false);
        this.anulacionAbierta.set(null);
        this.mensaje.set(`Cobro #${c.id} anulado: ${this.simbolo(c.moneda)} ${Number(c.montoTotal).toFixed(2)} vuelve al saldo de `
          + c.abonos.map((a) => `la venta #${a.ventaId}`).join(', ') + '.');
        this.cargar();
      },
      error: (err: HttpErrorResponse) => {
        this.guardando.set(false);
        this.errorDialogo.set(this.mensajeDeError(err, 'No se pudo anular el cobro.'));
      },
    });
  }

  // ── Devoluciones ────────────────────────────────────────────

  abrirDevolucion(d: Devolucion) {
    this.devolucionForm.reset();
    this.errorDialogo.set('');
    this.devolucionAbierta.set(d);
  }

  cerrarDevolucion() {
    if (!this.guardando()) this.devolucionAbierta.set(null);
  }

  confirmarDevolucion() {
    const d = this.devolucionAbierta();
    if (!d) return;
    if (this.devolucionForm.invalid) {
      this.devolucionForm.markAllAsTouched();
      this.errorDialogo.set('Indique la fecha de la devolución (no puede ser futura).');
      return;
    }
    const v = this.devolucionForm.getRawValue();
    this.guardando.set(true);
    this.errorDialogo.set('');
    this.cobranzaService.registrarDevolucion(d.id, {
      fecha: v.fecha || null,
      metodoPago: v.metodoPago,
      referencia: v.referencia.trim() || null,
      notas: v.notas.trim() || null,
    }).subscribe({
      next: () => {
        this.guardando.set(false);
        this.devolucionAbierta.set(null);
        this.mensaje.set(`Devolución registrada: ${this.simbolo(d.moneda)} ${Number(d.monto).toFixed(2)} a ${d.clienteNombre} (venta #${d.ventaId}).`);
        this.cargar();
      },
      error: (err: HttpErrorResponse) => {
        this.guardando.set(false);
        this.errorDialogo.set(this.mensajeDeError(err, 'No se pudo registrar la devolución.'));
      },
    });
  }

  // ── Ayudas ──────────────────────────────────────────────────

  simbolo(moneda: string): string {
    return moneda === 'DOLARES' ? 'US$' : 'S/';
  }

  metodosHistorial() {
    return this.cobros().some(c => c.metodoPago === 'RETENCION')
      ? [...this.metodos, { valor: 'RETENCION' as MetodoPago, etiqueta: 'Retención histórica' }]
      : this.metodos;
  }

  etiquetaMetodo(m: string): string {
    if (m === 'RETENCION') return 'Retención histórica';
    return this.metodos.find((x) => x.valor === m)?.etiqueta ?? m;
  }

  private isoHoy(): string {
    const d = new Date();
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  }

  private mensajeDeError(err: HttpErrorResponse, porDefecto: string): string {
    if (err.status === 0) return 'No hay conexión con el servidor. Revise que el backend esté encendido.';
    const errores = err.error?.errores as Record<string, string> | undefined;
    if (errores) return Object.values(errores).join(' · ');
    if (typeof err.error?.message === 'string' && err.error.message.trim()) return err.error.message;
    if (err.status === 401) return 'Su sesión venció. Inicie sesión de nuevo antes de registrar el cobro.';
    if (err.status === 403) return 'Su usuario no tiene permiso para esta operación.';
    if (err.status >= 500) return 'El servidor no pudo completar la solicitud. Revise el historial de cobros antes de volver a intentarlo.';
    return porDefecto;
  }
}
