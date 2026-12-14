import { OrdenMovilComponent } from '../../../core/layout/orden-movil';
import { TarjetaMovilComponent } from '../../../core/layout/tarjeta-movil';
import { FiltroDatos, esDatoPrueba } from '../../../core/datos/datos-prueba';
import { ImportarVentas } from './importar-ventas';
import { EmisionVentaComponent } from './emision-venta';
import { EstadoEtiquetaComponent } from '../../../core/layout/estado-etiqueta';
import { ResumenEconomicoComponent } from './resumen-economico';
import { DialogoFocoDirective } from '../../../core/layout/dialogo-foco';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { timer, take } from 'rxjs';
import { MantenimientoService } from '../../postventa/mantenimiento/mantenimiento-service';
import { Mantenimiento } from '../../postventa/mantenimiento/mantenimiento.model';
import { importeVigente,cantidadConservada,subtotalConservado } from './importes-venta';
import { totalmenteDevuelta, etiquetaCobro, claseCobro } from './estado-devolucion';
import { validarDevolucion } from './validar-devolucion';
import { Component, ChangeDetectorRef, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { AuthService } from '../../../core/auth/auth.service';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { VentaService } from './venta-service';
import { DetalleVentaResponse, EstadoVenta, VentaResponse } from './venta.model';
import { textoPrecioEditado } from './precio-editado';
import { claseCorreo, confirmacionReenvio, detalleEntrega, etiquetaAmbiente, etiquetaCorreo, fechaHora, origenEnvio, puedeReenviarCorreo,
  yaSeEnvio } from './entrega-correo';
import { OpcionesNota, EntregaCorreo } from '../../../core/services/facturacion-service';
import { DescargaService } from '../../../core/services/descarga-service';
import { DocumentoSunat, EnvioSunat, EstadoSunatVenta, FacturacionService } from '../../../core/services/facturacion-service';
import {
  avisoPlazo, claseSunat, documentosSunat, etiquetaCorta, etiquetaResultado, etiquetaSunat, fechaCorta,
  motivoReemplazo, porConfirmar, puedeReenviar,
} from './sunat-documento';
import { CobranzaService } from '../../cobranza/cobro/cobranza-service';
import { IconoComponent } from '../../../core/layout/icono';
import { PaginadorComponent } from '../../../core/layout/paginador';
import { CamposOrden, Orden, OrdenComponent, ordenarLista, ordenParaServidor } from '../../../core/layout/orden';

/** Columnas ordenables (en "Pagos atrasados" se ordena en el navegador; en el reporte, el servidor). */
const CAMPOS_ORDEN: CamposOrden<VentaResponse> = {
  id: (v) => v.id,
  cliente: (v) => v.clienteNombre,
  fecha: (v) => v.fechaVenta,
  estado: (v) => v.estado,
  // En soles, para que US$ 20 000 quede por encima de S/ 66 000 (igual que el orden del servidor)
  total: (v) => importeVigente(v) * (v.moneda === 'DOLARES' && v.tipoCambio ? Number(v.tipoCambio) : 1),
};

interface Agregado {
  moneda: 'SOLES' | 'DOLARES';
  cantidad: number;
  montoTotal: number;
  ticketPromedio: number;
}

@Component({
  selector: 'app-venta-list',
  standalone: true,
  imports: [OrdenMovilComponent,TarjetaMovilComponent,EmisionVentaComponent,ImportarVentas,EstadoEtiquetaComponent,ResumenEconomicoComponent, DialogoFocoDirective, PaginadorComponent, OrdenComponent, IconoComponent, CommonModule, FormsModule, RouterLink],
  templateUrl: './venta-list.html',
  styleUrls: ['./venta-list.css', './devolucion-dialogo.css'],
})
export class VentaListComponent implements OnInit {
  comprobanteActualizado(){this.recargar();}
  private readonly cambios = inject(ChangeDetectorRef);
  cierreDevolucion=signal<VentaResponse|null>(null);
  cerrandoDevolucion=signal(false);
  errorCierre=signal('');
  motivoCierre='Cierre por devolución total del cliente';
  totalmenteDevuelta=totalmenteDevuelta;
  abrirCierre(v:VentaResponse) { this.motivoCierre='Cierre por devolución total del cliente';this.errorCierre.set('');this.cierreDevolucion.set(v); }
  cerrarDialogoDevolucion() { if(!this.cerrandoDevolucion()) this.cierreDevolucion.set(null); }
  confirmarCierreDevolucion() {
    const v=this.cierreDevolucion();if(!v || this.cerrandoDevolucion()) return;
    if(this.motivoCierre.trim().length<5){this.errorCierre.set('Explique el motivo del cierre.');return;}
    this.cerrandoDevolucion.set(true);this.errorCierre.set('');
    this.ventaService.cerrarDevolucion(v.id,this.motivoCierre).subscribe({next:()=>{
      this.cerrandoDevolucion.set(false);this.cierreDevolucion.set(null);
      this.mensaje.set(`Venta #${v.id} devuelta totalmente. Se cancelaron las visitas pendientes y se conservaron las notas y devoluciones registradas.`);this.recargar();
    },error:e=>{this.cerrandoDevolucion.set(false);this.errorCierre.set(e.error?.message ?? 'No se pudo cerrar la devolución.');}});
  }
  etiquetaCobro=etiquetaCobro;
  claseCobro=claseCobro;
  importeVigente=importeVigente;
  tieneAccionesMoviles(v: VentaResponse): boolean {
    const estado = this.sunat(v);
    const pdf = !!v.comprobanteId && !estado?.porEmitir && !v.origenImportacion && estado?.comprobante?.estado !== 'PORTAL';
    const cobrar = v.estado === 'REGISTRADA' && v.estadoPago !== 'PAGADO' && !totalmenteDevuelta(v);
    const anular = v.estado === 'REGISTRADA' && this.puedeAnular() && !v.origenImportacion
      && estado?.comprobante?.estado !== 'PORTAL' && (totalmenteDevuelta(v) || !v.creditoDevoluciones);
    return pdf || cobrar || anular;
  }
  cantidadConservada=cantidadConservada;
  subtotalConservado=subtotalConservado;
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);
  readonly esDetalle = this.route.snapshot.paramMap.has('id');
  readonly ventaId = signal<number | null>(null);
  private readonly mantenimientoService = inject(MantenimientoService);
  readonly visitasPorVenta = signal<Record<number, Mantenimiento[]>>({});
  readonly cargandoVisitas = signal<Set<number>>(new Set());
  readonly erroresVisitas = signal<Record<number, string>>({});

  cargarVisitas(id: number) {
    if (this.cargandoVisitas().has(id)) return;
    this.cargandoVisitas.update(actual => new Set(actual).add(id));
    this.erroresVisitas.update(actual => ({ ...actual, [id]: '' }));
    const terminar = () => this.cargandoVisitas.update(actual => {
      const pendientes = new Set(actual); pendientes.delete(id); return pendientes;
    });
    this.mantenimientoService.deVenta(id).subscribe({
      next: visitas => {
        this.visitasPorVenta.update(actual => ({ ...actual, [id]: visitas }));
        terminar();
      },
      error: () => {
        this.erroresVisitas.update(actual => ({ ...actual, [id]: 'No se pudieron cargar las visitas de esta venta.' }));
        terminar();
      },
    });
  }

  parcial: OpcionesNota | null = null;
  motivoParcial = '';
  cantidades: Record<number, number> = {};
  stock: Record<number, boolean> = {};
  solicitud = '';
  enviandoParcial = false;
  errorParcial = '';
  abrirParcial(id: number) {
    this.facturacion.opcionesNota(id).subscribe({next: o => {
      this.parcial=o; this.motivoParcial=''; this.cantidades=Object.fromEntries(o.lineas.map(l=>[l.detalleVentaId,0])); this.stock={}; this.solicitud=crypto.randomUUID(); this.errorParcial=''; this.cambios.markForCheck();
    }, error: e => this.error.set(e.error?.message ?? 'No se pudo cargar la devolución.')});
  }
  unidadesParcial(): number {
    return this.parcial?.lineas.reduce((n,l)=> n + (Number.isInteger(this.cantidades[l.detalleVentaId]) && this.cantidades[l.detalleVentaId]>0 && this.cantidades[l.detalleVentaId]<=l.disponible ? this.cantidades[l.detalleVentaId] : 0),0) ?? 0;
  }
  productosParcial(): number {
    return this.parcial?.lineas.filter(l=>Number.isInteger(this.cantidades[l.detalleVentaId]) && this.cantidades[l.detalleVentaId]>0 && this.cantidades[l.detalleVentaId]<=l.disponible).length ?? 0;
  }
  cerrarParcial() { if (!this.enviandoParcial) this.parcial=null; }
  guardarParcial() {
    if (!this.parcial || this.enviandoParcial) return;
    this.errorParcial=validarDevolucion(this.parcial.lineas,this.cantidades,this.motivoParcial) ?? '';
    if(this.errorParcial) return;
    const validacion=validarDevolucion(this.parcial.lineas,this.cantidades,this.motivoParcial);
    if(validacion) { this.errorParcial=validacion; return; }
    this.errorParcial='';
    const lineas=this.parcial.lineas.filter(l => (this.cantidades[l.detalleVentaId] ?? 0)>0).map(l => ({detalleVentaId:l.detalleVentaId,cantidad:this.cantidades[l.detalleVentaId],reingresarStock:this.stock[l.detalleVentaId] ?? false}));
    this.enviandoParcial=true;
    this.facturacion.emitirNota(this.parcial.comprobanteId, {solicitudId:this.solicitud,motivo:this.motivoParcial,lineas}).subscribe({next:()=> {
      this.enviandoParcial=false; this.parcial=null; this.mensaje.set('Devolución registrada. Revise la nota de crédito y los reembolsos pendientes.'); this.recargar();
    }, error:e=> {this.enviandoParcial=false; this.errorParcial=e.error?.message ?? (e.status===0 ? 'No se pudo conectar con el servidor. Revise la conexión antes de reintentar.' : 'No se pudo registrar la nota. Revise los datos e inténtelo de nuevo.'); this.cambios.markForCheck();}});
  }
  /** Solo ADMIN modifica/elimina/anula (el backend lo vuelve a exigir con 403). */
  private readonly auth = inject(AuthService);
  /** ADMIN o asistente con el permiso ANULAR_VENTAS delegado (el backend exige lo mismo). */
  readonly puedeImportar = computed(() => this.auth.puede('IMPORTAR_VENTAS'));
  importacionTerminada(): void { this.buscar(); }
  readonly puedeAnular = computed(() => this.auth.puede('ANULAR_VENTAS'));

  private ventaService = inject(VentaService);
  private descargaService = inject(DescargaService);
  private facturacion = inject(FacturacionService);
  private cobranzaService = inject(CobranzaService);
  exportando = signal(false);

  ventas = signal<VentaResponse[]>([]);
  /** Columna por la que se ordena (clic en el encabezado); null = la más nueva primero. */
  orden = signal<Orden | null>(null);
  /** En el reporte el servidor ya ordenó todas las páginas; la lista de atrasadas llega completa y se ordena aquí. */
  readonly ventasVisibles = computed(() =>
    this.vista() === 'ATRASADAS' ? ordenarLista(this.ventas(), this.orden(), CAMPOS_ORDEN) : this.ventas());
  /** Estado ante SUNAT del comprobante (y nota de crédito) de cada venta de la página. */
  private estadosSunat = signal(new Map<number, EstadoSunatVenta>());
  /** Historial de envíos a SUNAT abierto por documento ('c' + id o 'n' + id), cargado al abrirlo. */
  historialSunat = signal(new Map<string, EnvioSunat[]>());
  // Paginación del reporte (en "Pagos atrasados" se muestra la lista completa, que es corta)
  pagina = signal(0);
  tamano = signal(20);
  total = signal(0);
  totalPaginas = signal(0);
  /** Totales del filtro completo que calcula el servidor (en la vista de atrasadas se calculan aquí). */
  private resumenServidor = signal<Agregado[] | null>(null);
  private anuladasServidor = signal<number | null>(null);
  vista = signal<'REPORTE' | 'ATRASADAS'>('REPORTE');
  loading = signal(false);
  error = signal('');
  mensaje = signal('');
  /** Tras anular una venta ya pagada: muestra el enlace a Cobranza › Devoluciones. */
  devolucionPendiente = signal(false);

  // Filtros: se aplican solo al pulsar "Buscar" (no en cada cambio de fecha)
  estado: EstadoVenta | '' = '';
  desde = '';
  datos: FiltroDatos = 'TODOS';
  readonly esDatoPrueba = esDatoPrueba;
  hasta = '';

  /**
   * Agregados calculados en el navegador a partir de los totales que ya calculó el servidor.
   * Solo cuentan las ventas REGISTRADAS (una anulada no es ingreso) y se separan por moneda.
   */
  readonly agregados = computed<Agregado[]>(() => {
    const delServidor = this.resumenServidor();
    if (delServidor) return delServidor;
    const vigentes = this.ventas().filter((v) => v.estado === 'REGISTRADA');
    return (['SOLES', 'DOLARES'] as const)
      .map((moneda) => {
        const ventas = vigentes.filter((v) => v.moneda === moneda);
        const montoTotal = ventas.reduce((suma, v) => suma + importeVigente(v), 0);
        return {
          moneda,
          cantidad: ventas.length,
          montoTotal,
          ticketPromedio: ventas.length ? montoTotal / ventas.length : 0,
        };
      })
      .filter((a) => a.cantidad > 0);
  });

  readonly cantidadAnuladas = computed(
    () => this.anuladasServidor() ?? this.ventas().filter((v) => v.estado === 'ANULADA').length,
  );

  ngOnInit() {
    const aviso = history.state?.mensaje;
    if (typeof aviso === 'string') this.mensaje.set(aviso);
    if (this.esDetalle) {
      this.route.paramMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(parametros => {
        const id = Number(parametros.get('id'));
        this.ventaId.set(id);
        this.cargarVentaDetalle();
      });
      timer(5000,5000).pipe(take(12),takeUntilDestroyed(this.destroyRef)).subscribe(()=>{
        const venta=this.ventas()[0];
        if(!venta)return;
        const estado=this.sunat(venta);
        if(!estado||estado.porEmitir||documentosSunat(estado).some(l=>l.d.estado==='PENDIENTE'&&!l.d.simulado&&!porConfirmar(l.d)))
          this.cargarEstadosSunat();
      });
      return;
    }
    // Aviso que deja otra pantalla al navegar aquí (p. ej. "Convertir en venta" de una proforma).
    this.buscar();
  }

  buscar() {
    this.error.set('');
    if (this.desde && this.hasta && this.desde > this.hasta) {
      this.error.set('La fecha "desde" no puede ser posterior a "hasta".');
      return;
    }
    this.vista.set('REPORTE');
    this.pagina.set(0);
    this.cargarPagina();
  }

  ordenar(o: Orden | null) {
    this.orden.set(o);
    if (this.vista() === 'REPORTE') {
      this.pagina.set(0);
      this.cargarPagina();
    }
  }

  irAPagina(p: number) {
    this.pagina.set(p);
    this.cargarPagina();
  }

  cambiarTamano(t: number) {
    this.tamano.set(t);
    this.pagina.set(0);
    this.cargarPagina();
  }

  private cargarPagina() {
    this.loading.set(true);
    this.ventaService.reportePagina({ estado: this.estado, desde: this.desde, hasta: this.hasta, datos: this.datos }, this.pagina(), this.tamano(),
        ordenParaServidor(this.orden()))
      .subscribe({
        next: (r) => {
          this.ventas.set(r.ventas.contenido);
          this.cargarEstadosSunat();
          this.total.set(r.ventas.total);
          this.totalPaginas.set(r.ventas.totalPaginas);
          this.resumenServidor.set(r.resumen);
          this.anuladasServidor.set(r.anuladas);
          this.loading.set(false);
        },
        error: (err: HttpErrorResponse) => {
          this.loading.set(false);
          this.error.set(err.error?.message ?? 'No se pudo cargar el reporte de ventas.');
        },
      });
  }

  limpiar() {
    this.estado = '';
    this.datos = 'TODOS';
    this.desde = '';
    this.hasta = '';
    this.buscar();
  }

  verAtrasadas() {
    this.vista.set('ATRASADAS');
    this.resumenServidor.set(null);
    this.anuladasServidor.set(null);
    this.cargar(this.ventaService.listarPagosAtrasados());
  }

  cargarVentaDetalle() {
    const id = this.ventaId();
    this.ventas.set([]);
    this.estadosSunat.set(new Map());
    this.error.set('');
    if (!id || !Number.isSafeInteger(id) || id < 1) {
      this.error.set('El número de venta no es válido.');
      this.loading.set(false);
      return;
    }
    this.loading.set(true);
    this.ventaService.obtener(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: venta => {
        if (this.ventaId() !== id) return;
        this.ventas.set([venta]);
        this.loading.set(false);
        this.cargarEstadosSunat();
        this.cargarVisitas(id);
      },
      error: (err: HttpErrorResponse) => {
        if (this.ventaId() !== id) return;
        this.loading.set(false);
        this.error.set(err.status === 404 ? 'No se encontró esta venta.' : 'No se pudo cargar el detalle de la venta. Inténtelo nuevamente.');
      },
    });
  }

  private recargar() {
    if (this.esDetalle) { this.cargarVentaDetalle(); return; }
    if (this.vista() === 'ATRASADAS') this.verAtrasadas();
    else this.cargarPagina();   // se queda en la misma página
  }

  private cargar(peticion: ReturnType<VentaService['listar']>) {
    this.loading.set(true);
    peticion.subscribe({
      next: (data) => {
        this.ventas.set(data);
        this.cargarEstadosSunat();
        this.loading.set(false);
      },
      error: (err: HttpErrorResponse) => {
        this.loading.set(false);
        this.error.set(err.error?.message ?? 'No se pudo cargar el reporte de ventas.');
      },
    });
  }

  /** Antes de confirmar se consulta cuánto pagó el cliente: si anula, hay que devolvérselo (auditoría A8). */
  anular(v: VentaResponse) {
    this.error.set('');
    this.cobranzaService.pagadoDeVenta(v.id).subscribe({
      next: (p) => this.confirmarAnulacion(v, Number(p.pagado)),
      error: (err: HttpErrorResponse) =>
        this.error.set(err.status === 404 ? 'La venta ya no existe.' : 'No se pudo consultar lo pagado de la venta. Inténtalo de nuevo.'),
    });
  }

  // ── Anulación de una venta: motivo obligatorio y queda quién la anuló (auditoría M4) ──
  anulacionAbierta = signal<{ v: VentaResponse; pagado: number } | null>(null);
  motivoAnulacion = '';
  anulando = signal(false);
  errorAnulacion = signal('');

  /** Abre el diálogo de anulación (antes era un confirm sin motivo). */
  private confirmarAnulacion(v: VentaResponse, pagado: number) {
    this.motivoAnulacion = '';
    this.errorAnulacion.set('');
    this.anulacionAbierta.set({ v, pagado });
  }

  cerrarAnulacion() {
    if (!this.anulando()) this.anulacionAbierta.set(null);
  }

  montoEn(v: VentaResponse, n: number): string {
    return `${this.simbolo(v.moneda)} ${n.toFixed(2)}`;
  }

  anularConMotivo() {
    const a = this.anulacionAbierta();
    if (!a) return;
    const motivo = this.motivoAnulacion.trim();
    if (motivo.length < 5) {
      this.errorAnulacion.set('Indique el motivo de la anulación (al menos 5 caracteres).');
      return;
    }
    const { v, pagado } = a;
    this.anulando.set(true);
    this.errorAnulacion.set('');
    this.ventaService.anular(v.id, motivo).subscribe({
      next: () => {
        this.anulando.set(false);
        this.anulacionAbierta.set(null);
        this.mensaje.set(`Venta #${v.id} anulada: stock restaurado, mantenimientos cancelados y nota de crédito emitida.` +
          (pagado > 0 ? ` Queda por devolver ${this.montoEn(v, pagado)} a ${v.clienteNombre}.` : ''));
        this.devolucionPendiente.set(pagado > 0);
        this.recargar();
      },
      error: (err: HttpErrorResponse) => {
        this.anulando.set(false);
        this.errorAnulacion.set(
          err.error?.errores?.motivo ?? err.error?.message
            ?? (err.status === 404 ? 'La venta ya no existe.' : 'No se pudo anular la venta. Inténtalo de nuevo.'));
        if (err.status === 409) this.recargar();
      },
    });
  }

  /** Excel con los mismos filtros del reporte (hojas "Ventas" y "Detalle"). */
  exportarExcel() {
    this.exportando.set(true);
    this.descargaService
      .descargar('/v1/admin/ventas/exportar', `ventas_${this.descargaService.hoy()}.xlsx`,
        { estado: this.estado, desde: this.desde, hasta: this.hasta, datos: this.datos })
      .subscribe({
        next: () => this.exportando.set(false),
        error: () => {
          this.exportando.set(false);
          this.error.set('No se pudo generar el Excel de ventas.');
        },
      });
  }

  /** Pide el estado SUNAT de los comprobantes de las ventas mostradas (Facturación es otro módulo). */
  private cargarEstadosSunat() {
    // También las registradas sin comprobante: pueden estar "por emitir" (falta la cuenta de detracciones)
    const ids = this.ventas().filter((v) => v.comprobanteId || v.estado === 'REGISTRADA').map((v) => v.id);
    if (!ids.length) {
      this.estadosSunat.set(new Map());
      return;
    }
    this.facturacion.estados(ids).subscribe({
      next: (lista) => this.estadosSunat.set(new Map(lista.map((e) => [e.ventaId, e]))),
      // Sin estado SUNAT la lista sigue sirviendo: no se muestra error
      error: () => this.estadosSunat.set(new Map()),
    });
  }
  actualizarEstadoSunat(){this.cargarEstadosSunat();}

  sunat(v: VentaResponse): EstadoSunatVenta | undefined {
    return this.estadosSunat().get(v.id);
  }

  // Reglas de pantalla del comprobante electrónico: viven en sunat-documento.ts (funciones puras, con pruebas)
  porConfirmar = porConfirmar;
  etiquetaSunat = etiquetaSunat;
  documentosSunat = documentosSunat;
  etiquetaCorta = etiquetaCorta;
  claseSunat = claseSunat;
  puedeReenviar = puedeReenviar;
  fechaCorta = fechaCorta;
  avisoPlazo = (d: DocumentoSunat) => avisoPlazo(d);
  etiquetaResultado = etiquetaResultado;

  reenviarSunat(d: DocumentoSunat, esNota: boolean) {
    this.error.set('');
    this.facturacion.reenviar(d.id, esNota).subscribe({
      next: () => {
        this.mensaje.set(`${d.numero} se volvió a enviar a SUNAT. El estado se actualiza en unos segundos.`);
        setTimeout(() => this.cargarEstadosSunat(), 4000);
      },
      error: (err: HttpErrorResponse) => this.error.set(err.error?.message ?? `No se pudo reenviar ${d.numero}.`),
    });
  }

  /**
   * Comprobante de reemplazo: SUNAT rechazó este comprobante con constancia, su número ya no sirve y se emite
   * otro con número nuevo para la misma venta. No cambia el stock, el cobro ni los mantenimientos.
   */
  reemplazarSunat(d: DocumentoSunat, v: VentaResponse) {
    const motivo = motivoReemplazo(d) + '\n\n';
    const ok = confirm(
      motivo +
        `¿Emitir un comprobante nuevo para la venta #${v.id} de ${v.clienteNombre}?\n\n` +
        (d.fueraDePlazo
          ? `El comprobante nuevo sale con fecha de hoy y los datos actuales del cliente. `
          : `Antes, corrija en Clientes el dato que indica SUNAT: el comprobante nuevo sale con los datos actuales del cliente. `) +
        `La venta, el stock, el cobro y los mantenimientos no cambian; ${d.numero} queda en el historial` +
        (d.fueraDePlazo ? '.' : ' con su constancia de rechazo.'),
    );
    if (!ok) return;
    this.error.set('');
    this.facturacion.reemplazar(d.id).subscribe({
      next: (nuevo) => {
        this.mensaje.set(`Se emitió ${nuevo.serie}-${Number(nuevo.numero)} en reemplazo de ${d.numero}. ` +
          `Se envía a SUNAT en segundo plano; el estado se actualiza en unos segundos.`);
        this.cargarEstadosSunat();
        setTimeout(() => this.cargarEstadosSunat(), 4000);
      },
      error: (err: HttpErrorResponse) => this.error.set(err.error?.message ?? `No se pudo reemplazar ${d.numero}.`),
    });
  }

  private claveHistorial(d: DocumentoSunat, esNota: boolean): string {
    return (esNota ? 'n' : 'c') + d.id;
  }

  historialDe(d: DocumentoSunat, esNota: boolean): EnvioSunat[] | undefined {
    return this.historialSunat().get(this.claveHistorial(d, esNota));
  }

  /** Abre o cierra el historial de envíos a SUNAT de un documento (cada respuesta, con su constancia). */
  alternarHistorial(d: DocumentoSunat, esNota: boolean) {
    const clave = this.claveHistorial(d, esNota);
    if (this.historialSunat().has(clave)) {
      const mapa = new Map(this.historialSunat());
      mapa.delete(clave);
      this.historialSunat.set(mapa);
      return;
    }
    this.facturacion.envios(d.id, esNota).subscribe({
      next: (envios) => this.historialSunat.set(new Map(this.historialSunat()).set(clave, envios)),
      error: () => this.error.set(`No se pudo cargar el historial de envíos de ${d.numero}.`),
    });
  }

  /** XML o CDR de un envío del historial (p. ej. la constancia de un rechazo anterior). */
  descargarEnvio(d: DocumentoSunat, e: EnvioSunat, archivo: 'xml' | 'cdr') {
    const nombre = archivo === 'xml' ? `${d.numero}_intento${e.intento}.xml` : `CDR_${d.numero}_intento${e.intento}.zip`;
    this.descargaService.descargar(this.facturacion.rutaArchivoEnvio(e.id, archivo), nombre).subscribe({
      error: () => this.error.set(`No se pudo descargar el ${archivo === 'xml' ? 'XML' : 'CDR'} del intento ${e.intento} de ${d.numero}.`),
    });
  }

  /** XML firmado o constancia de recepción (CDR) guardados del envío a SUNAT. */
  descargarSunat(d: DocumentoSunat, esNota: boolean, archivo: 'xml' | 'cdr') {
    const nombre = archivo === 'xml' ? `${d.numero}.xml` : `CDR_${d.numero}.zip`;
    this.descargaService.descargar(this.facturacion.rutaArchivo(d.id, esNota, archivo), nombre).subscribe({
      error: () => this.error.set(`No se pudo descargar el ${archivo === 'xml' ? 'XML' : 'CDR'} de ${d.numero}.`),
    });
  }

  // ── Entrega del comprobante por correo (estado, historial y reenvío) ──
  etiquetaCorreo = etiquetaCorreo;
  etiquetaAmbiente = etiquetaAmbiente;
  claseCorreo = claseCorreo;
  detalleEntrega = detalleEntrega;
  puedeReenviarCorreo = puedeReenviarCorreo;
  fechaHora = fechaHora;
  origenEnvio = origenEnvio;
  /** Historial de envíos por correo abierto, por id de comprobante. */
  historialCorreo = signal(new Map<number, EntregaCorreo>());
  reenviandoCorreo = signal<number | null>(null);

  alternarHistorialCorreo(comprobanteId: number) {
    if (this.historialCorreo().has(comprobanteId)) {
      const mapa = new Map(this.historialCorreo());
      mapa.delete(comprobanteId);
      this.historialCorreo.set(mapa);
      return;
    }
    this.facturacion.entregaCorreo(comprobanteId).subscribe({
      next: (e) => this.historialCorreo.set(new Map(this.historialCorreo()).set(comprobanteId, e)),
      error: () => this.error.set('No se pudo cargar el historial de envíos por correo.'),
    });
  }

  /** Reenvío al correo registrado del cliente; si ya se había enviado, el servidor exige confirmarlo. */
  reenviarCorreo(c: EntregaCorreo, numero: string) {
    if (!confirm(confirmacionReenvio(c, numero))) return;
    this.error.set('');
    this.reenviandoCorreo.set(c.comprobanteId);
    this.facturacion.reenviarCorreo(c.comprobanteId, yaSeEnvio(c)).subscribe({
      next: () => {
        this.reenviandoCorreo.set(null);
        this.mensaje.set(`${numero} se está enviando por correo a ${c.correoCliente}. El estado se actualiza en unos segundos.`);
        if (this.historialCorreo().has(c.comprobanteId)) this.alternarHistorialCorreo(c.comprobanteId);
        setTimeout(() => this.cargarEstadosSunat(), 4000);
      },
      error: (err: HttpErrorResponse) => {
        this.reenviandoCorreo.set(null);
        this.error.set(err.error?.message ?? `No se pudo enviar ${numero} por correo.`);
      },
    });
  }

  /** PDF del comprobante: el mismo que se adjunta al correo. */
  descargarPdfComprobante(d: DocumentoSunat, esNota = false) {
    this.descargaService.descargar(this.facturacion.rutaPdf(d.id, esNota), `${d.numero}.pdf`).subscribe({
      error: () => this.error.set(`No se pudo descargar el PDF de ${d.numero}.`),
    });
  }

  /** PDF de la factura o boleta de la venta. */
  descargarComprobante(v: VentaResponse) {
    this.descargaService.descargar(`/v1/admin/facturacion/ventas/${v.id}/pdf`, `comprobante_venta_${v.id}.pdf`).subscribe({
      error: () => this.error.set(`No se pudo descargar el comprobante de la venta #${v.id}.`),
    });
  }

  /** "Precio de catálogo S/ 525.00, se vendió a S/ 560.00 (editado por lucy: …)" si se editó (auditoría M1). */
  textoPrecio(d: DetalleVentaResponse, moneda: string): string | null {
    return textoPrecioEditado(d, this.simbolo(moneda));
  }

  simbolo(moneda: string): string {
    return moneda === 'DOLARES' ? 'US$' : 'S/';
  }

  getEstadoPagoClass(estado: string): string {
    switch (estado) {
      case 'PAGADO': return 'badge-success';
      case 'ATRASADO': return 'badge-danger';
      default: return 'badge-warning';
    }
  }

  getTipoPagoLabel(tipo: string): string {
    return tipo === 'CONTADO' ? 'Contado' : 'Crédito';
  }
}
