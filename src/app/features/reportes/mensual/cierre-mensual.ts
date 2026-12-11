import { Component, inject, signal, computed } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { HttpClient, HttpParams } from '@angular/common/http';
import { ApiService } from '../../../core/services/api-service';
import { DescargaService } from '../../../core/services/descarga-service';

export interface CuadroMensual {
  moneda: string;
  ventasConIgv: number;
  comprasConIgv: number;
  diferenciaComercial: number;
  ingresosNetos: number;
  igvVentas: number;
  igvCompras: number;
  diferenciaIgv: number;
  igvEstimadoAPagar: number;
  saldoIgvFavor: number;
  tasaRentaPorcentaje: number | null;
  rentaSinRedondear: number | null;
  rentaEstimada: number | null;
  totalEstimado: number | null;
  estimacionParcial: boolean;
}
export interface ReporteMensual {
  cobranza?: { totales: { moneda:string; ventas:number; constancias:number; recibidoJD:number|null; pendienteJD:number; constanciasPendientes:number; saldoPendiente:number; reembolsosPendientes:number; reembolsosRealizados:number; ventasSinDesglose:number }[];
    ventas:{ventaId:number;fechaVenta:string;cliente:string;importes:{moneda:string;importeVigente:number;deduccionesRegistradas:number;dineroRecibidoJD:number|null;saldoPorCobrarJD:number;deduccionesPendientes:number;saldoVenta:number;reembolsosPendientes:number;contadoDeclarado:boolean;clienteId:number}}[] };
  fiscal?: { totales: FiscalTotal[]; saldoAnterior: SaldoFiscal; documentos: Record<string, RevisionFiscal> };
  tasaRentaPorcentaje?: number;
  cuadros?: CuadroMensual[];
  periodo: string;
  resumen: {
    moneda: string;
    ventasVigentes: number;
    compras: number;
    igvVentasVigentes: number;
    igvComprasRegistradas: number;
    documentosValidos: number;
    notasValidas: number;
    igvDocumentosNeto: number;
    diferenciaIgvReferencial: number;
    diferenciaIgvOperativa: number;
  }[];
  movimientos: {
    tipo: string;
    id: number;
    fecha: string;
    numero: string | null;
    tercero: string | null;
    moneda: string;
    estado: string;
    ambiente: string | null;
    base: number;
    igv: number;
    total: number;
    incluido: boolean;
    detalles?: {
      clave: string;
      descripcion: string;
      tipoProducto: string;
      cantidad: number;
      base: number;
      igv: number;
      total: number;
    }[];
  }[];
  observaciones: string[];
}
type Movimiento = ReporteMensual['movimientos'][number];
interface RevisionFiscal { periodo: string; estado: string; credito: number; igvOriginal: number; sustento: string }
interface SaldoFiscal { periodo: string; igv: number; renta: number; sustento: string; version: number | null }
interface DocumentoFiscal { clave: string; fecha: string; numero: string; tercero: string; moneda: string; igv: number; periodo: string; estadoCredito: string; creditoValidado: number; sustento: string; version: number | null }
interface FiscalTotal { moneda: string; ingresosNetos: number; igvVentas: number; creditoValidado: number; igvPendiente: number; igvNoAplicable: number; saldoIgvAnterior: number; saldoRentaAnterior: number; igvAPagar: number; saldoIgvSiguiente: number; rentaBruta: number | null; rentaAPagar: number | null; saldoRentaSiguiente: number | null; totalEstimado: number | null; comprasPendientes: number }

@Component({
  selector: 'app-cierre-mensual',
  imports: [FormsModule, DecimalPipe, RouterLink],
  templateUrl: './cierre-mensual.html',
  styleUrl: './cierre-mensual.css',
})
export class CierreMensualComponent {
  private http = inject(HttpClient);
  private api = inject(ApiService);
  private descarga = inject(DescargaService);
  periodo = new Date().getFullYear() + '-' + String(new Date().getMonth() + 1).padStart(2, '0');
  tasaRenta = 1;
  datos = signal<ReporteMensual | null>(null);
  error = signal('');
  cargando = signal(false);
  exportando = signal(false);
  guardando = signal(false);
  mensaje = signal('');
  errorRevision = signal('');
  documentosRevision = signal<DocumentoFiscal[]>([]);
  buscandoRevision = signal(false);
  origenRevision = this.periodo;
  documentoRevision = signal<DocumentoFiscal | null>(null);
  periodoRevision = this.periodo;
  estadoRevision = 'PENDIENTE';
  creditoRevision = 0;
  sustentoRevision = '';
  saldoEdicion: SaldoFiscal = { periodo: '', igv: 0, renta: 0, sustento: '', version: null };
  cuadrosVista = computed(() => (this.datos()?.cuadros ?? []).map(c => {
    const f = this.datos()?.fiscal?.totales.find(f => f.moneda === c.moneda);
    return f ? { ...c, ingresosNetos: f.ingresosNetos, igvVentas: f.igvVentas,
      igvCompras: f.creditoValidado, diferenciaIgv: f.igvVentas - f.creditoValidado,
      igvEstimadoAPagar: f.igvAPagar, saldoIgvFavor: f.saldoIgvSiguiente,
      rentaEstimada: f.rentaAPagar, totalEstimado: f.totalEstimado } : c;
  }));
  fiscal(moneda: string) { return this.datos()?.fiscal?.totales.find(f => f.moneda === moneda); }
  sinDocumentosFiscales(moneda: string) {
    return !!this.datos()?.fiscal && !this.datos()?.movimientos.some(f => f.moneda === moneda && f.incluido && (f.tipo === 'COMPROBANTE' || f.tipo === 'NOTA_CREDITO'));
  }
  revision(f: Movimiento) { return this.datos()?.fiscal?.documentos[f.tipo + ':' + f.id]; }
  estadoCredito(estado: string) { return ({ VALIDADO: 'Crédito fiscal validado', NO_APLICA: 'Sin crédito fiscal', PENDIENTE: 'Crédito fiscal por revisar' } as Record<string, string>)[estado] ?? estado; }
  private urlRevision = '/v1/admin/reportes/cierre-mensual/revision';
  private actualizarCierreMostrado() {
    const r = this.datos();
    if (r) { this.periodo = r.periodo; this.tasaRenta = r.tasaRentaPorcentaje ?? 1; }
    this.consultar();
  }
  cargarDocumentosRevision(abrirClave?: string) {
    if (this.buscandoRevision() || this.guardando()) return;
    this.errorRevision.set(''); this.buscandoRevision.set(true);
    this.http.get<DocumentoFiscal[]>(this.api.buildUrl(this.urlRevision + '/documentos'), { params: { origen: this.origenRevision } }).subscribe({
      next: documentos => {
        this.documentosRevision.set(documentos); this.buscandoRevision.set(false);
        if (abrirClave) { const d = documentos.find(d => d.clave === abrirClave); if (d) this.editarRevision(d); }
      },
      error: e => { this.buscandoRevision.set(false); this.errorRevision.set(e.error?.message ?? 'No se pudieron cargar los documentos.'); }
    });
  }
  revisarMovimiento(f: Movimiento) {
    this.origenRevision = f.fecha.slice(0, 7);
    this.cargarDocumentosRevision(f.tipo + ':' + f.id);
  }
  editarRevision(d: DocumentoFiscal) {
    this.documentoRevision.set(d); this.periodoRevision = d.periodo; this.estadoRevision = d.estadoCredito;
    this.creditoRevision = d.creditoValidado; this.sustentoRevision = d.sustento; this.errorRevision.set('');
  }
  validarTodoCredito() { const d = this.documentoRevision(); if (d) { this.estadoRevision = 'VALIDADO'; this.creditoRevision = d.igv; } }
  guardarRevision() {
    const d = this.documentoRevision(); if (!d || this.guardando()) return;
    this.guardando.set(true); this.errorRevision.set('');
    this.http.put(this.api.buildUrl(this.urlRevision + '/documentos/' + encodeURIComponent(d.clave)), {
      periodo: this.periodoRevision, estadoCredito: this.estadoRevision, creditoValidado: this.creditoRevision,
      sustento: this.sustentoRevision, version: d.version
    }).subscribe({
      next: () => { this.guardando.set(false); this.documentoRevision.set(null); this.mensaje.set('Revisión guardada. El cierre y el Excel usan estos datos.'); this.actualizarCierreMostrado(); this.cargarDocumentosRevision(); },
      error: e => { this.guardando.set(false); this.errorRevision.set(e.error?.message ?? 'No se pudo guardar la revisión.'); }
    });
  }
  guardarSaldos() {
    const r = this.datos(); if (!r || this.guardando()) return;
    this.guardando.set(true); this.errorRevision.set('');
    this.http.put(this.api.buildUrl(this.urlRevision + '/saldos/' + r.periodo), this.saldoEdicion).subscribe({
      next: () => { this.guardando.set(false); this.mensaje.set('Saldos anteriores guardados para ' + r.periodo + '.'); this.actualizarCierreMostrado(); },
      error: e => { this.guardando.set(false); this.errorRevision.set(e.error?.message ?? 'No se pudieron guardar los saldos.'); }
    });
  }
  seleccion = signal(new Set<string>());
  claves = computed(() => this.datos()?.movimientos.flatMap((f) => this.clavesFila(f)) ?? []);
  todas = computed(
    () => this.claves().length > 0 && this.claves().every((c) => this.seleccion().has(c)),
  );
  parcial = computed(() => this.seleccion().size > 0 && !this.todas());
  vistaPrevia = computed(() => {
    const grupos = new Map<string, { tipo: string; moneda: string; total: number }>();
    for (const f of this.datos()?.movimientos ?? []) {
      const total = f.detalles?.length
        ? f.detalles.filter((d) => this.seleccion().has(d.clave)).reduce((s, d) => s + d.total, 0)
        : this.marcada(f)
          ? f.total
          : 0;
      if (!this.clavesFila(f).some((c) => this.seleccion().has(c))) continue;
      const clave = f.tipo + f.moneda;
      const grupo = grupos.get(clave) ?? {
        tipo: this.nombreTipo(f.tipo),
        moneda: f.moneda,
        total: 0,
      };
      grupo.total += total;
      grupos.set(clave, grupo);
    }
    return [...grupos.values()];
  });
  clavesFila(f: Movimiento): string[] {
    return f.detalles?.length ? f.detalles.map((d) => d.clave) : [f.tipo + ':' + f.id];
  }
  marcada(f: Movimiento): boolean {
    return this.clavesFila(f).every((c) => this.seleccion().has(c));
  }
  incompleta(f: Movimiento): boolean {
    return !this.marcada(f) && this.clavesFila(f).some((c) => this.seleccion().has(c));
  }
  cambiar(claves: string[], marcado: boolean): void {
    const nuevas = new Set(this.seleccion());
    for (const c of claves) {
      if (marcado) nuevas.add(c);
      else nuevas.delete(c);
    }
    this.seleccion.set(nuevas);
  }
  seleccionarTipo(tipo: string): void {
    this.seleccion.set(
      new Set(
        this.datos()
          ?.movimientos.filter((f) => f.tipo === tipo)
          .flatMap((f) => this.clavesFila(f)) ?? [],
      ),
    );
  }
  nombreTipo(tipo: string): string {
    return (
      (
        {
          VENTA: 'Ventas',
          COMPRA: 'Compras',
          COMPROBANTE: 'Comprobantes',
          NOTA_CREDITO: 'Notas de crédito',
        } as Record<string, string>
      )[tipo] ?? tipo
    );
  }
  constructor() {
    this.consultar();
  }
  private parametros() {
    const [a, m] = this.periodo.split('-').map(Number);
    return new HttpParams().set('anio', a).set('mes', m).set('tasaRenta', this.tasaRenta);
  }
  consultar() {
    if (this.cargando() || this.exportando() || this.guardando()) return;
    if (
      !Number.isFinite(this.tasaRenta) ||
      this.tasaRenta < 0 ||
      this.tasaRenta > 100 ||
      Math.abs(this.tasaRenta * 10000 - Math.round(this.tasaRenta * 10000)) > 0.000001
    ) {
      this.error.set('Indique una tasa de renta entre 0 y 100 %, con hasta cuatro decimales.');
      return;
    }
    if (!/^20\d{2}-(0[1-9]|1[0-2])$/.test(this.periodo)) {
      this.error.set('Seleccione un mes válido.');
      return;
    }
    this.cargando.set(true);
    this.error.set('');
    this.datos.set(null);
    this.seleccion.set(new Set());
    this.http
      .get<ReporteMensual>(this.api.buildUrl('/v1/admin/reportes/cierre-mensual'), {
        params: this.parametros(),
      })
      .subscribe({
        next: (r) => {
          this.datos.set({ ...r, tasaRentaPorcentaje: r.tasaRentaPorcentaje ?? this.tasaRenta });
          if (r.fiscal) this.saldoEdicion = { ...r.fiscal.saldoAnterior };
          this.seleccion.set(new Set(r.movimientos.flatMap((f) => this.clavesFila(f))));
          this.cargando.set(false);
        },
        error: (e) => {
          this.error.set(e.error?.message ?? 'No se pudo consultar el cierre mensual.');
          this.cargando.set(false);
        },
      });
  }
  exportar(completo = false) {
    const r = this.datos();
    if (!r || this.exportando() || this.guardando() || this.cargando()) return;
    if (!completo && !this.seleccion().size) {
      this.error.set('Marque al menos un movimiento o detalle para exportar.');
      return;
    }
    this.error.set('');
    this.exportando.set(true);
    const [a, m] = r.periodo.split('-');
    const filtros = { anio: a, mes: m, tasaRenta: String(r.tasaRentaPorcentaje ?? 1) };
    const peticion = completo
      ? this.descarga.descargar(
          '/v1/admin/reportes/cierre-mensual/exportar',
          `cierre_mensual_${r.periodo}.xlsx`,
          filtros,
        )
      : this.descarga.descargarSeleccion(
          '/v1/admin/reportes/cierre-mensual/exportar',
          `cierre_mensual_${r.periodo}_seleccion.xlsx`,
          { claves: [...this.seleccion()] },
          filtros,
        );
    peticion.subscribe({
      next: () => this.exportando.set(false),
      error: () => {
        this.exportando.set(false);
        this.error.set('No se pudo descargar el reporte.');
      },
    });
  }
}
