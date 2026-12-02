import { Component, inject, signal, computed } from '@angular/core';
import { DecimalPipe } from '@angular/common';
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

@Component({
  selector: 'app-cierre-mensual',
  imports: [FormsModule, DecimalPipe],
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
    if (this.cargando() || this.exportando()) return;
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
    if (!r || this.exportando()) return;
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
