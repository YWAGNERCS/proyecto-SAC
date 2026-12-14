import { CambiosSinGuardarDirective, confirmarSalidaConCambios } from '../../../core/layout/cambios-sin-guardar';
import { SelectBuscableDirective } from '../../../core/layout/select-buscable';
import { Component, OnInit, computed, inject, signal, viewChild } from '@angular/core';
import { SelectorDetraccionComponent } from '../tributos/selector-detraccion';
import { RevisionEmisionComponent, RevisionEmision } from './revision-emision';
import { CommonModule } from '@angular/common';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, map, of, startWith, switchMap, timer } from 'rxjs';
import { AbstractControl, FormArray, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Router, RouterLink } from '@angular/router';
import { ResumenVentaPrevia, VentaService } from './venta-service';
import { ClienteService } from '../../clientes/cliente/cliente-service';
import { ProductoService } from '../../catalogo/producto/producto-service';
import { VentaDirectaRequest } from './venta.model';
import { Cliente } from '../../clientes/cliente/cliente.model';
import { Producto, precioVenta, requiereMantenimiento, controlaStock, tipoProducto } from '../../catalogo/producto/producto.model';
import { Moneda, TipoCambioService, convertir, simboloMoneda } from '../../../core/services/tipo-cambio-service';
import { DescuentoService } from '../../../core/services/descuento-service';
import { IconoComponent } from '../../../core/layout/icono';
import { ClienteFormComponent } from '../../clientes/cliente/cliente-form';
import { RutinaMantenimiento, RutinaMantenimientoComponent, resumenRutina } from '../../postventa/mantenimiento/rutina-mantenimiento';
import { AuthService } from '../../../core/auth/auth.service';
import { errorFechaVenta, fechaLarga, fechaMinimaVenta, fechaParaEnviar, hoyIso } from './fecha-venta';
import { avisoUltimaCompra, errorPrecioEditado } from './precio-editado';
import { EditarPrecioComponent, PrecioElegido } from './editar-precio';

const IGV = 0.18;

/** Validador de la colección completa: el mismo producto no puede repetirse en dos líneas. */
function sinProductosRepetidos(control: AbstractControl): ValidationErrors | null {
  const ids = (control as FormArray).controls
    .map((linea) => Number(linea.get('productoId')?.value))
    .filter((id) => id > 0);
  return new Set(ids).size !== ids.length ? { productoRepetido: true } : null;
}

@Component({
  selector: 'app-venta-form',
  standalone: true,
  imports: [CambiosSinGuardarDirective,SelectBuscableDirective, IconoComponent, CommonModule, ReactiveFormsModule, RouterLink, ClienteFormComponent, RutinaMantenimientoComponent,
    EditarPrecioComponent, SelectorDetraccionComponent, RevisionEmisionComponent],
  templateUrl: './venta-form.html',
  styleUrl: './venta-form.css',
})
export class VentaFormComponent implements OnInit {
  readonly clienteDialogo = viewChild(ClienteFormComponent);
  cerrarClienteDialogo(): void { if (confirmarSalidaConCambios(!!this.clienteDialogo()?.hayCambiosSinGuardar())) this.creandoCliente.set(false); }
  private formularioGuardado = false;
  hayCambiosSinGuardar(): boolean { return !this.formularioGuardado && (this.trabajoContratado() !== 'SOLO_BIENES' || this.detraccion() !== 'NO_SUJETO' || this.form.dirty || this.detalles.controls.some(l => l.controls.productoId.value > 0) || this.rutina() !== null || !!this.clienteDialogo()?.hayCambiosSinGuardar()); }

  readonly revisionEmision=signal<RevisionEmision|null>(null);
  readonly resultadoIncierto=signal(false);
  private pedidoRevisado:VentaDirectaRequest|null=null;
  private claveRevisada='';
  readonly trabajoContratado=signal<import('../../ventas/tributos/selector-detraccion').TrabajoContratado>('SOLO_BIENES');
  readonly detraccion = signal<import('../../catalogo/producto/producto.model').ClasificacionDetraccion | null>('NO_SUJETO');
  readonly selectorDetraccion = viewChild(SelectorDetraccionComponent);
  private fb = inject(FormBuilder);
  private ventaService = inject(VentaService);
  private tipoCambioService = inject(TipoCambioService);
  private descuentoService = inject(DescuentoService);
  private clienteService = inject(ClienteService);
  private productoService = inject(ProductoService);
  private router = inject(Router);
  private auth = inject(AuthService);

  /** Fecha real de la venta (auditoría M3): solo el administrador o con el permiso "Ventas con fecha pasada". */
  readonly puedeFechaPasada = computed(() => this.auth.puede('VENTA_FECHA_PASADA'));
  readonly hoy = hoyIso();
  readonly fechaMinima = fechaMinimaVenta();
  /** Subir el precio de una línea (auditoría M1): el administrador o con el permiso "Editar precio en la venta". */
  readonly puedeEditarPrecio = computed(() => this.auth.puede('EDITAR_PRECIO'));
  /** Línea cuyo diálogo "Editar precio" está abierto (-1 = ninguno). */
  readonly lineaEditandoPrecio = signal(-1);

  clientes = signal<Cliente[]>([]);
  productos = signal<Producto[]>([]);
  readonly categoriaSeleccionada = signal<string | null>(null);
  readonly categoriasProductos = computed(() => {
    const grupos = new Map<string, {clave:string; nombre:string; cantidad:number}>();
    for (const producto of this.productos()) {
      const categoria = this.categoriaDelProducto(producto);
      const grupo = grupos.get(categoria.clave);
      if (grupo) grupo.cantidad++;
      else grupos.set(categoria.clave, {...categoria, cantidad:1});
    }
    return [...grupos.values()].sort((a,b) => a.nombre.localeCompare(b.nombre,'es'));
  });
  readonly productosDeCategoria = computed(() => this.productos().filter(p =>
    this.categoriaDelProducto(p).clave === this.categoriaSeleccionada()));
  readonly nombreCategoria = computed(() => this.categoriasProductos()
    .find(c => c.clave === this.categoriaSeleccionada())?.nombre ?? '');

  private categoriaDelProducto(p: Producto) {
    const tipo = tipoProducto(p);
    const nombre = p.categoriaNombre?.trim() || (tipo === 'EQUIPO' ? 'Equipos'
      : tipo === 'MATERIAL' ? 'Materiales' : tipo === 'SERVICIO' ? 'Servicios' : 'Sin categoría');
    return {clave: p.categoriaId != null ? `categoria:${p.categoriaId}` : `nombre:${nombre}`, nombre};
  }

  seleccionarCategoria(clave: string) {
    if (clave === this.categoriaSeleccionada()) return;
    this.categoriaSeleccionada.set(clave);
    this.lineaAbierta.set(-1);
    for (const linea of this.detalles.controls) {
      if (!linea.controls.productoId.value) linea.controls.busqueda.setValue('');
    }
  }
  errorMessage = signal('');
  loading = signal(false);
  /** Diálogo "Nuevo cliente": registrar al cliente sin salir de la venta. */
  creandoCliente = signal(false);
  /** Descuento máximo por línea (%) del usuario actual (el backend lo vuelve a validar). */
  topeDescuento = signal(0);
  /** Índice de la línea cuyo autocomplete está abierto (-1 = ninguno). */
  lineaAbierta = signal(-1);

  readonly form = this.fb.nonNullable.group({
    clienteId: [0, [Validators.min(1)]],
    tipoPago: ['CONTADO' as 'CONTADO' | 'CREDITO'],
    diasCredito: [30, [Validators.min(1)]],
    moneda: ['SOLES' as Moneda],
    fechaVenta: [hoyIso()],
    tipoCambio: [null as number | null, [Validators.min(1), Validators.max(10)]],
    detalles: this.fb.array([this.crearLinea()], [Validators.minLength(1), sinProductosRepetidos]),
  });

  get detalles() {
    return this.form.controls.detalles;
  }

  /** Valor de las líneas como señal, para que los computed se recalculen solos. */
  private readonly lineas = toSignal(this.detalles.valueChanges, {
    initialValue: this.detalles.getRawValue(),
  });
  private readonly tipoPago = toSignal(this.form.controls.tipoPago.valueChanges, {
    initialValue: this.form.controls.tipoPago.value,
  });

  /** Producto elegido en cada línea (undefined si aún no se eligió). */
  readonly productosPorLinea = computed(() =>
    this.lineas().map((l) => this.productos().find((p) => p.id === Number(l.productoId))),
  );

  private readonly moneda = toSignal(this.form.controls.moneda.valueChanges, {
    initialValue: this.form.controls.moneda.value,
  });
  private readonly tipoCambio = toSignal(this.form.controls.tipoCambio.valueChanges, {
    initialValue: this.form.controls.tipoCambio.value,
  });
  /** Tipo de cambio que propuso SUNAT hoy (para avisar si el vendedor lo cambió). */
  readonly tipoCambioSunat = signal<number | null>(null);
  readonly avisoTipoCambio = signal<string | null>(null);

  /** Precio de catálogo en la moneda de la venta (convertido si el producto está en la otra moneda). */
  readonly preciosCatalogoPorLinea = computed(() =>
    this.productosPorLinea().map((p) =>
      p ? convertir(precioVenta(p), p.moneda ?? 'SOLES', this.moneda(), this.tipoCambio()) : null,
    ),
  );

  /** Precio que se cobra: el editado si se cambió, si no el de catálogo. */
  readonly preciosPorLinea = computed(() =>
    this.preciosCatalogoPorLinea().map((c, i) => {
      const editado = this.lineas()[i]?.precioEditado;
      return editado !== null && editado !== undefined && c !== null ? Number(editado) : c;
    }),
  );

  /** Vista previa: el subtotal real lo calcula el backend con el precio vigente al guardar. */
  readonly subtotales = computed(() =>
    this.lineas().map((l, i) =>
      (this.preciosPorLinea()[i] ?? 0) * Number(l.cantidad || 0) * (1 - Number(l.descuento || 0) / 100)),
  );
  readonly subtotal = computed(() => this.subtotales().reduce((suma, s) => suma + s, 0));
  readonly igv = computed(() => this.subtotal() * IGV);
  readonly total = computed(() => this.subtotal() + this.igv());

  readonly simbolo = computed(() => simboloMoneda(this.moneda()));
  /** Hay productos en otra moneda: sin tipo de cambio no se pueden convertir. */
  readonly requiereTipoCambio = computed(() =>
    this.productosPorLinea().some((p) => !!p && (p.moneda ?? 'SOLES') !== this.moneda()),
  );
  readonly faltaTipoCambio = computed(() => this.requiereTipoCambio() && !this.tipoCambio());

  readonly esCredito = computed(() => this.tipoPago() === 'CREDITO');

  /** Hay un equipo de climatización o refrigeración: se muestra "Implementar rutinas de mantenimiento". */
  readonly conEquipos = computed(() => this.productosPorLinea().some((p) => requiereMantenimiento(p)));
  /** Rutina elegida; solo viaja si la venta sigue teniendo equipos (si se quitan, no se programa nada). */
  readonly rutina = signal<RutinaMantenimiento | null>(null);
  private readonly rutinaAEnviar = computed(() => (this.conEquipos() ? this.rutina() : null));

  private readonly valorFormulario = toSignal(this.form.valueChanges, {initialValue: this.form.getRawValue()});
  readonly revisionResumen = signal(0);
  private readonly solicitudResumen = computed(() => {
    this.valorFormulario();
    this.revisionResumen();
    if (this.detraccion() === null || this.form.invalid || this.faltaTipoCambio() || this.errorFecha()
        || this.lineas().some((_, i) => this.excedeDescuento(i))) return null;
    return this.solicitudVenta();
  });
  private readonly resultadoResumen = toSignal(toObservable(this.solicitudResumen).pipe(switchMap(solicitud => {
    const clave = JSON.stringify(solicitud);
    if (!solicitud) return of({clave, cargando: false, datos: null as ResumenVentaPrevia | null, error: ''});
    return timer(250).pipe(
      switchMap(() => this.ventaService.resumenDirecta(solicitud)),
      map(datos => ({clave, cargando: false, datos, error: ''})),
      catchError((err: HttpErrorResponse) => of({clave, cargando: false, datos: null,
        error: err.error?.message || 'No se pudo consultar el resumen. Revise la conexión antes de registrar la venta.'})),
      startWith({clave, cargando: true, datos: null, error: ''}),
    );
  })));
  readonly resumenVenta = computed(() => {
    const r = this.resultadoResumen();
    return r?.clave === JSON.stringify(this.solicitudResumen()) ? r.datos : null;
  });
  readonly errorResumen = computed(() => {
    const r = this.resultadoResumen();
    return r?.clave === JSON.stringify(this.solicitudResumen()) ? r.error : '';
  });
  readonly consultandoResumen = computed(() => !!this.solicitudResumen() && (!this.resultadoResumen()
    || this.resultadoResumen()!.clave !== JSON.stringify(this.solicitudResumen()) || this.resultadoResumen()!.cargando));

  ngOnInit() {
    this.descuentoService.tope().subscribe({ next: (t) => this.topeDescuento.set(t) });
    this.clienteService.listarTodos().subscribe({
      next: (data: Cliente[]) => this.clientes.set(data),
      error: () => this.errorMessage.set('No se pudieron cargar los clientes.'),
    });
    this.productoService.listarTodos().subscribe({
      next: (data) => this.productos.set(data),
      error: () => this.errorMessage.set('No se pudieron cargar los productos.'),
    });
    // Otra moneda: los precios editados (que estaban en la anterior) vuelven al de catálogo
    this.form.controls.moneda.valueChanges.subscribe(() => this.detalles.controls.forEach((_, i) => this.quitarPrecio(i)));
    // Con fecha pasada, se propone el tipo de cambio SUNAT de ese día
    this.form.controls.fechaVenta.valueChanges.subscribe((f) => {
      if (f && !errorFechaVenta(f)) this.cargarTipoCambio(f);
    });
    this.cargarTipoCambio(null);
  }

  /** Tipo de cambio SUNAT del día de la venta (null = hoy): se propone, pero el vendedor puede cambiarlo si lo negoció. */
  private cargarTipoCambio(fecha: string | null) {
    const pedido = fecha && fecha !== this.hoy ? this.tipoCambioService.delDia(fecha) : this.tipoCambioService.hoy();
    pedido.subscribe({
      next: (tc) => {
        this.tipoCambioSunat.set(tc.venta);
        this.form.controls.tipoCambio.setValue(tc.venta);
        this.avisoTipoCambio.set(`SUNAT ${tc.fecha}: compra ${tc.compra.toFixed(3)} · venta ${tc.venta.toFixed(3)}`);
      },
      error: () => this.avisoTipoCambio.set('No se pudo obtener el tipo de cambio de SUNAT: escríbalo a mano.'),
    });
  }

  /** Error de la fecha de la venta, o '' si está bien. */
  errorFecha(): string {
    return errorFechaVenta(this.form.controls.fechaVenta.value) ?? '';
  }

  /**
   * Una línea del detalle. `busqueda` solo sirve al autocomplete y NO se envía:
   * al backend viajan productoId, cantidad y el descuento (%) de la línea.
   */
  private crearLinea() {
    return this.fb.nonNullable.group({
      busqueda: [''],
      productoId: [0, [Validators.min(1)]],
      cantidad: [1, [Validators.required, Validators.min(1)]],
      descuento: [0, [Validators.min(0), Validators.max(100)]],
      /** Precio editado (auditoría M1) en la moneda de la venta; null = el de catálogo. */
      precioEditado: [null as number | null],
      motivoPrecio: [''],
    });
  }

  // ── Editar precio (auditoría M1) ────────────────────────────

  /** Aviso de la línea si la última compra del producto salió más cara que su costo del catálogo. */
  avisoCompra(i: number): string | null {
    const p = this.productosPorLinea()[i];
    return p ? avisoUltimaCompra(p, precioVenta(p), simboloMoneda(p.moneda)) : null;
  }

  precioEditado(i: number): boolean {
    const v = this.lineas()[i]?.precioEditado;
    return v !== null && v !== undefined;
  }

  guardarPrecio(i: number, e: PrecioElegido) {
    this.detalles.at(i).patchValue({ precioEditado: e.precio, motivoPrecio: e.motivo });
    this.lineaEditandoPrecio.set(-1);
  }

  quitarPrecio(i: number) {
    this.detalles.at(i)?.patchValue({ precioEditado: null, motivoPrecio: '' });
    if (this.lineaEditandoPrecio() === i) this.lineaEditandoPrecio.set(-1);
  }

  /** El tope depende del usuario, por eso se revisa aparte del validador fijo. */
  excedeDescuento(i: number): boolean {
    return Number(this.lineas()[i]?.descuento || 0) > this.topeDescuento();
  }

  agregarLinea() {
    this.detalles.push(this.crearLinea());
  }

  quitarLinea(i: number) {
    if (this.detalles.length > 1) {
      this.detalles.removeAt(i);
      this.lineaAbierta.set(-1);
    }
  }

  // ── Autocomplete ────────────────────────────────────────────

  sugerencias(i: number): Producto[] {
    const texto = (this.lineas()[i]?.busqueda ?? '').trim().toLowerCase();
    const seleccionado = this.productosPorLinea()[i];
    if (!texto || texto === seleccionado?.nombre.trim().toLowerCase()) return this.productosDeCategoria();
    return this.productosDeCategoria().filter((p) => p.nombre.toLowerCase().includes(texto));
  }

  /** Al escribir se descarta la selección anterior: hay que volver a elegir de la lista. */
  onBuscar(i: number) {
    this.detalles.at(i).controls.productoId.setValue(0);
    this.quitarPrecio(i);
    this.lineaAbierta.set(i);
  }

  elegirProducto(i: number, producto: Producto) {
    this.detalles.at(i).patchValue({ productoId: producto.id, busqueda: producto.nombre, precioEditado: null, motivoPrecio: '' });
    this.lineaAbierta.set(-1);
  }

  cerrarSugerencias(i: number) {
    // Espera al click sobre la sugerencia antes de cerrar la lista
    setTimeout(() => {
      if (this.lineaAbierta() === i) this.lineaAbierta.set(-1);
    }, 150);
  }

  /** Precio en la moneda del propio producto (para la lista de búsqueda). */
  precio(p: Producto): number {
    return precioVenta(p);
  }

  simboloDe(moneda: string | undefined): string {
    return simboloMoneda(moneda);
  }

  controlaStock(p: Producto | undefined): boolean {
    return controlaStock(p);
  }

  /** Aviso anticipado; la validación definitiva de stock la hace el backend (409). */
  excedeStock(i: number): boolean {
    const p = this.productosPorLinea()[i];
    return this.controlaStock(p) && Number(this.lineas()[i]?.cantidad) > Number(p?.stockActual ?? 0);
  }

  // ── Guardar ─────────────────────────────────────────────────

  /**
   * Cliente recién registrado (o ya existente con ese RUC/DNI) desde el diálogo: se agrega a la lista
   * si no estaba, en orden alfabético, y queda seleccionado en la venta.
   */
  clienteCreado(c: Cliente) {
    if (c.id && !this.clientes().some((x) => x.id === c.id)) {
      this.clientes.update((lista) => [...lista, c].sort((a, b) => a.nombreORazonSocial.localeCompare(b.nombreORazonSocial)));
    }
    this.form.controls.clienteId.setValue(c.id ?? 0);
    this.form.controls.clienteId.markAsDirty();
    this.form.controls.clienteId.markAsTouched();
    this.creandoCliente.set(false);
  }

  confirmarYGuardar() {
    if(this.loading() || this.resultadoIncierto())return;
    if (this.selectorDetraccion()?.valido() === false) {
      this.errorMessage.set('Revise la opción de detracción antes de registrar la venta.');
      return;
    }
    this.errorMessage.set('');
    if (this.lineas().some((_, i) => this.excedeDescuento(i))) {
      this.errorMessage.set(`El descuento por línea no puede superar ${this.topeDescuento()} %.`);
      return;
    }
    if (this.errorFecha()) {
      this.errorMessage.set(this.errorFecha());
      return;
    }
    // El tipo de cambio pudo moverse después de editar: el precio editado tiene que seguir por encima del de catálogo
    for (let i = 0; i < this.detalles.length; i++) {
      const l = this.lineas()[i];
      const catalogo = this.preciosCatalogoPorLinea()[i];
      if (this.precioEditado(i) && catalogo !== null) {
        const error = errorPrecioEditado(catalogo, Number(l.precioEditado), l.motivoPrecio);
        if (error) {
          this.errorMessage.set(`${this.productosPorLinea()[i]?.nombre}: ${error}`);
          return;
        }
      }
    }
    if (this.form.invalid || this.faltaTipoCambio()) {
      this.form.markAllAsTouched();
      if (this.faltaTipoCambio()) {
        this.errorMessage.set('Hay productos en otra moneda: ingrese el tipo de cambio para convertirlos.');
      }
      return;
    }

    const valor = this.form.getRawValue();
    const cliente = this.clientes().find((c) => c.id === Number(valor.clienteId));
    const previa = this.resumenVenta();
    if (!previa) {
      this.errorMessage.set(this.errorResumen() || 'Espere a que termine la revisión de importes antes de confirmar.');
      return;
    }
    this.pedidoRevisado=this.solicitudVenta();
    this.claveRevisada=JSON.stringify(this.pedidoRevisado);
    this.revisionEmision.set({cliente:cliente?.nombreORazonSocial??'',documentoCliente:cliente?.ruc||cliente?.dni,
      comprobante:previa.comprobante,ambiente:previa.ambienteEmision??'NO_CONFIGURADO',moneda:valor.moneda,total:previa.total,
      pago:valor.tipoPago==='CREDITO'?`Crédito a ${valor.diasCredito} días`:'Contado (pago directo a JD; constancia aparte)',
      productos:this.productosPorLinea().map((p,i)=>({nombre:p?.nombre??'',cantidad:Number(valor.detalles[i].cantidad),
        precio:this.preciosPorLinea()[i]??0,descuento:Number(valor.detalles[i].descuento||0)})),
      porcentaje:previa.porcentaje,deposito:previa.depositoSoles,neto:previa.pagoJD,
      notas:[this.lineaTipoCambio(valor.tipoCambio).trim(),this.lineaMantenimiento().trim(),
        fechaParaEnviar(valor.fechaVenta)?`Fecha de venta: ${fechaLarga(valor.fechaVenta)}.`:''].filter(Boolean)});
  }

  cerrarRevision(){if(!this.loading()){this.revisionEmision.set(null);this.pedidoRevisado=null;}}
  confirmarEmision(){
    if(this.loading()||this.resultadoIncierto())return;
    const revision=this.revisionEmision();
    if(!revision||!this.pedidoRevisado)return;
    
    if(this.claveRevisada!==JSON.stringify(this.solicitudVenta())||!this.resumenVenta()){
      this.cerrarRevision();this.errorMessage.set('Los datos cambiaron. Revise nuevamente antes de emitir.');return;
    }
    this.guardar({...this.pedidoRevisado,ambienteConfirmado:revision.ambiente});
  }

  /** Línea del resumen de confirmación; avisa si el tipo de cambio no es el de SUNAT. */
  private lineaTipoCambio(tc: number | null): string {
    if (!tc) return '';
    const sunat = this.tipoCambioSunat();
    const distinto = sunat && Number(tc) !== sunat ? ` (distinto al de SUNAT: ${sunat.toFixed(3)})` : '';
    return `Tipo de cambio: S/ ${Number(tc).toFixed(3)} por US$${distinto}\n`;
  }

  /** Línea del resumen de confirmación sobre los mantenimientos. */
  private lineaMantenimiento(): string {
    if (!this.conEquipos()) return '';
    const r = this.rutinaAEnviar();
    return r ? `Mantenimiento: ${resumenRutina(r)}\n` : 'Sin rutina de mantenimiento (no se programarán visitas)\n';
  }

  hayServiciosDetraccion(){return this.productosPorLinea().some(p=>!!p&&tipoProducto(p)==='SERVICIO');}
  hayEquiposDetraccion(){return this.productosPorLinea().some(p=>!!p&&tipoProducto(p)==='EQUIPO');}
  private solicitudVenta(): VentaDirectaRequest {
    const valor = this.form.getRawValue();
    return {
      clienteId: Number(valor.clienteId),
      clasificacionDetraccion: this.detraccion(),
      trabajoContratado:this.trabajoContratado(),
      items: valor.detalles.map((l) => ({
        productoId: Number(l.productoId),
        cantidad: Number(l.cantidad),
        descuentoPorcentaje: Number(l.descuento || 0),
        precioUnitario: l.precioEditado !== null ? Number(l.precioEditado) : null,
        motivoPrecio: l.precioEditado !== null ? l.motivoPrecio : null,
      })),
      tipoPago: valor.tipoPago,
      diasCredito: valor.tipoPago === 'CREDITO' ? Number(valor.diasCredito) : undefined,
      moneda: valor.moneda,
      tipoCambio: valor.tipoCambio ? Number(valor.tipoCambio) : null,
      rutinaMantenimiento: this.rutinaAEnviar(),
      fechaVenta: this.puedeFechaPasada() ? fechaParaEnviar(valor.fechaVenta) : null,
    };
  }

  private guardar(payload:VentaDirectaRequest) {
    payload.conDetraccion = this.selectorDetraccion()?.seleccion() ?? null;

    this.loading.set(true);
    this.ventaService.registrarVentaDirecta(payload).subscribe({
      next: (venta) => {
        this.formularioGuardado = true;
        this.loading.set(false);
        this.revisionEmision.set(null);
        this.router.navigate(['/ventas',venta.id],{state:{mensaje:`Venta #${venta.id} registrada. Elija cómo emitir el comprobante: desde SGE-JD o en el portal SUNAT.`}});
      },
      error: (err: HttpErrorResponse) => {
        this.loading.set(false);
        if(err.status===0)this.resultadoIncierto.set(true);
        this.errorMessage.set(this.mensajeDeError(err));
      },
    });
  }

  /** Un mensaje distinto por cada error real que devuelve el backend. */
  private mensajeDeError(err: HttpErrorResponse): string {
    const detalle = err.error?.message ?? '';
    switch (err.status) {
      case 0:
        return 'No se pudo confirmar el resultado. Revise las ventas registradas antes de repetir la operación.';
      case 400:
        return `Datos inválidos: ${detalle}`;
      case 404:
        return `El cliente o un producto ya no existe (quizá se eliminó mientras llenabas el formulario). ${detalle}`;
      case 409:
        return `No se pudo registrar: ${detalle}`;
      default:
        return 'Error inesperado al registrar la venta. Inténtalo de nuevo.';
    }
  }
}
