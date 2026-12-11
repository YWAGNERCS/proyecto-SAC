import { Component, computed, inject, output, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { ApiService } from '../../../core/services/api-service';
import { SelectBuscableDirective } from '../../../core/layout/select-buscable';
import { ProductoService } from '../../catalogo/producto/producto-service';
import { Producto } from '../../catalogo/producto/producto.model';

export interface AjusteVentaAnterior {
  clave: string; productos: (number | null)[]; tipoCambio: number | null; cobradoJD: number | null;
  fechaCobro: string | null; medioPago: string | null; vencimiento: string | null;
}
export interface DocumentoAnterior {
  clave: string; archivo: string; origen: string; tipo: string; fecha: string; documentoCliente: string; cliente: string;
  clienteNuevo: boolean; moneda: string; tipoCambio: number | null; base: number; igv: number; total: number;
  tipoDeduccion: string; deduccion: number; depositoPEN: number | null; cobradoJD: number | null; fechaCobro: string | null;
  medioPago: string | null; vencimiento: string | null; pendienteJD: number | null; errores: string[];
  pagos?: { fecha: string; importe: number; medio: string }[];
  cuotas?: { vencimiento: string; monto: number }[];
  lineas: { nombre: string; cantidad: number; precio: number; base: number; productoId: number | null; productoAsociado: string | null }[];
}
export interface RevisionVentasAnteriores { huella: string; documentos: DocumentoAnterior[]; valida: boolean; }

@Component({
  selector: 'app-importar-ventas', imports: [DecimalPipe, FormsModule, RouterLink, SelectBuscableDirective],
  styleUrl: './importar-ventas.css',
  template: `
    <button class="btn btn-primary mb-3" type="button" (click)="abrir()" [disabled]="ocupado()">Importar ventas anteriores</button>
    @if (abierto()) {
      <section class="card mb-3 importacion-panel" aria-label="Importar ventas anteriores">
        <div class="d-flex justify-content-between gap-3"><h3>Ventas que ya se hicieron</h3><button class="btn btn-secondary" type="button" (click)="abierto.set(false)" [disabled]="ocupado()">Cerrar</button></div>
        <p>Cargue una plantilla Excel o los XML originales de facturas y boletas. Primero revisaremos los datos.</p>
        <ol class="importacion-pasos" aria-label="Pasos de importación">
          <li [class.actual]="!revision()" [attr.aria-current]="!revision() ? 'step' : null">1. Cargar archivo</li>
          <li [class.actual]="revision() && (!revision()?.valida || cambios())" [attr.aria-current]="revision() && (!revision()?.valida || cambios()) ? 'step' : null">2. Revisar datos</li>
          <li [class.actual]="revision()?.valida && !cambios()" [attr.aria-current]="revision()?.valida && !cambios() ? 'step' : null">3. Confirmar importación</li>
        </ol>
        <div class="importacion-aviso">Estas ventas quedarán como <strong>Importadas</strong>. No descontarán stock, no programarán visitas ni se enviarán a SUNAT o por correo.
          <details><summary>Si cargas XML</summary>El XML no confirma la aceptación por SUNAT. Conserva el PDF y el CDR originales.</details></div>
        <div class="importacion-carga">
          <button class="btn btn-secondary" type="button" (click)="descargar()" [disabled]="ocupado()">Descargar Excel por pasos</button>
          <div><label class="form-label" for="archivosVentas">Un Excel (.xlsx) o varios XML, hasta 5 MB en total</label>
            <input id="archivosVentas" type="file" accept=".xlsx,.xml" multiple (change)="seleccionar($event)" [disabled]="ocupado()" /></div>
          <button class="btn btn-primary" type="button" (click)="revisar()" [disabled]="!archivos.length || ocupado()">{{ revision() ? 'Volver a revisar' : 'Revisar archivos' }}</button>
        </div>
        <p><strong>Excel:</strong> completa 1 Ventas y 2 Productos. Usa 3 Pagos solo si ya cobraste y 4 Deducciones solo si corresponde.</p>
        <p class="muted">Se admiten operaciones con IGV 18 %, en PEN o USD. Los productos deben estar en el <a routerLink="/catalogo/productos">catálogo</a>; puede asociarlos durante la revisión. Los clientes nuevos se crearán al confirmar.</p>
        @if (error()) { <div class="importacion-error" role="alert">{{ error() }}</div> }
        @if (mensaje()) { <div class="importacion-exito" role="status">{{ mensaje() }}</div> }
        @if (resultados().length) { <p>Ver ventas importadas: @for (id of resultados(); track id) { <a [routerLink]="['/ventas', id]" style="margin-right: 12px;">Venta #{{id}}</a> } <a routerLink="/cobranza">Abrir Cobranza</a></p> }
        @if (ocupado()) { <p role="status">{{ guardando() ? 'Importando ventas…' : 'Revisando…' }}</p> }
        @if (revision(); as r) {
          <section class="importacion-resumen" aria-label="Resumen antes de importar">
            <h4>Resumen antes de importar</h4>
            <p>{{r.documentos.length}} ventas y {{clientesNuevos()}} clientes nuevos.</p>
            @if (cambios()) {
              <p class="importacion-pendiente" role="status">Hay cambios sin validar. Pulsa «Volver a revisar» para actualizar los importes y comprobar los datos.</p>
            } @else {
              <div class="importacion-tabla"><table class="table resumen-importes">
                <thead><tr><th>Moneda</th><th>Ventas</th><th>Total con IGV</th><th>Ya recibió JD</th><th>Falta pagar a JD</th><th>Constancias por acreditar</th><th>Saldo total pendiente</th></tr></thead>
                <tbody>@for (m of resumen(); track m.moneda) {
                  <tr><th scope="row">{{m.moneda === 'PEN' ? 'Soles (PEN)' : m.moneda === 'USD' ? 'Dólares (USD)' : m.moneda}}</th><td>{{m.ventas}}</td>
                    <td>{{m.total === null ? 'Por revisar' : (m.total | number:'1.2-2')}}</td>
                    <td>{{m.cobrado === null ? 'Por revisar' : (m.cobrado | number:'1.2-2')}}</td>
                    <td>{{m.pendiente === null ? 'Por revisar' : (m.pendiente | number:'1.2-2')}}</td>
                    <td>{{m.constancias === null ? 'Por revisar' : (m.constancias | number:'1.2-2')}}</td>
                    <td>{{m.saldo === null ? 'Por revisar' : (m.saldo | number:'1.2-2')}}</td></tr>
                }</tbody>
              </table></div>
              <p class="muted">Cada fila conserva su moneda. El saldo total incluye el pago pendiente a JD y las constancias por acreditar.</p>
              <p class="importacion-estado" [class.listo]="r.valida" [class.por-revisar]="!r.valida" role="status">{{r.valida ? 'Revisión completa. Puedes confirmar la importación.' : 'Falta corregir datos. Revisa los avisos de cada comprobante.'}}</p>
            }
          </section>
          <h4>{{ r.documentos.length }} comprobantes para revisar</h4>
          @for (d of r.documentos; track $index; let i = $index) {
            <article class="card mb-3 importacion-comprobante">
              <h4>{{ d.tipo }} {{ d.clave }} · {{ d.moneda }} {{ d.total | number:'1.2-2' }}</h4>
              <p>{{ d.fecha }} · {{ d.cliente }} · {{ d.documentoCliente }} @if (d.clienteNuevo) { <strong> (se creará el cliente)</strong> }</p>
              <div style="overflow: auto;"><table class="table"><thead><tr><th>Descripción original</th><th>Cantidad</th><th>Base sin IGV</th><th>Asociar a producto del catálogo</th></tr></thead>
                <tbody>@for (l of d.lineas; track $index; let j = $index) {
                  <tr><td>{{ l.nombre }}</td><td>{{ l.cantidad }}</td><td>{{ d.moneda }} {{ l.base | number:'1.2-2' }}</td><td style="min-width: 250px;">
                    <select appBuscable="Producto asociado" class="form-select" [attr.aria-label]="'Producto para ' + l.nombre" [attr.aria-invalid]="ajustes[i].productos[j] === null" [(ngModel)]="ajustes[i].productos[j]" (ngModelChange)="cambiado()" [disabled]="ocupado()">
                      <option [ngValue]="null">Seleccione un producto</option>
                      @for (p of productos(); track p.id) { <option [ngValue]="p.id">{{ p.nombre }}</option> }
                    </select>
                    @if (ajustes[i].productos[j] === null) { <div class="error-text">Seleccione un producto del catálogo para esta fila.</div> }
                    </td></tr>
                }</tbody></table></div>
              <div class="row">
                @if (d.moneda === 'USD') { <div class="col-md-3"><label class="form-label" [for]="'cambioAnterior'+i">Tipo de cambio original</label><input [id]="'cambioAnterior'+i" class="form-control" type="number" min="0.0001" step="0.0001" [(ngModel)]="ajustes[i].tipoCambio" (ngModelChange)="cambiado()" [disabled]="ocupado()" /></div> }
                <div class="col-md-3"><label class="form-label" [for]="'pagoAnterior'+i">Pago anterior a JD ({{d.moneda}})</label><input [id]="'pagoAnterior'+i" class="form-control" type="number" min="0" step="0.01" placeholder="0 si está pendiente" [readOnly]="(d.pagos?.length ?? 0) > 1" [(ngModel)]="ajustes[i].cobradoJD" (ngModelChange)="cambiado()" [disabled]="ocupado()" /></div>
                <div class="col-md-3"><label class="form-label" [for]="'venceAnterior'+i">Vencimiento del saldo</label><input [id]="'venceAnterior'+i" class="form-control" type="date" [readOnly]="!!d.cuotas?.length" [(ngModel)]="ajustes[i].vencimiento" (ngModelChange)="cambiado()" [disabled]="ocupado()" /></div>
              </div>
              @if ((ajustes[i].cobradoJD ?? 0) > 0 && (d.pagos?.length ?? 0) <= 1) {
                <div class="row mt-2"><div class="col-md-4"><label class="form-label" [for]="'fechaPagoAnterior'+i">Fecha real de ese pago</label><input [id]="'fechaPagoAnterior'+i" class="form-control" type="date" [(ngModel)]="ajustes[i].fechaCobro" (ngModelChange)="cambiado()" [disabled]="ocupado()" /></div>
                  <div class="col-md-4"><label class="form-label" [for]="'medioAnterior'+i">Medio de pago</label><select [id]="'medioAnterior'+i" class="form-select" [(ngModel)]="ajustes[i].medioPago" (ngModelChange)="cambiado()" [disabled]="ocupado()"><option [ngValue]="null">Seleccione</option><option value="EFECTIVO">Efectivo</option><option value="TRANSFERENCIA">Transferencia</option><option value="DEPOSITO">Depósito</option><option value="YAPE_PLIN">Yape / Plin</option><option value="CHEQUE">Cheque</option></select></div></div>
              }
              @if (d.cuotas?.length) { <p>Cuotas del XML (se conservarán): @for (c of d.cuotas; track $index) { <span>{{ c.vencimiento }}: {{ d.moneda }} {{ c.monto | number:'1.2-2' }}. </span> }</p> }
              @if ((d.pagos?.length ?? 0) > 1) { <p>Pagos del Excel: @for (p of d.pagos; track $index) { <span>{{p.fecha}}: {{d.moneda}} {{p.importe | number:'1.2-2'}} ({{p.medio}}). </span> } Para cambiarlos, corrige 3 Pagos y vuelve a subir el archivo.</p> }
              <p class="muted mt-2">Indique 0 si JD no recibió dinero. En la nueva plantilla puede anotar cada movimiento por separado en 3 Pagos.</p>
              @if (d.tipoDeduccion !== 'NINGUNA') { <div class="importacion-aviso">{{d.tipoDeduccion === 'DETRACCION' ? 'Detracción' : 'Retención'}}: {{d.moneda}} {{d.deduccion | number:'1.2-2'}}.
                @if (d.depositoPEN !== null) { Depósito: S/ {{d.depositoPEN | number:'1.2-2'}}. } La constancia se registra después en Cobranza; no la incluya como pago a JD.</div> }
              <p>Base: {{ d.base | number:'1.2-2' }} · IGV: {{ d.igv | number:'1.2-2' }} · Total: {{ d.total | number:'1.2-2' }} {{d.moneda}}.</p>
              @if (!cambios() && d.pendienteJD !== null) { <p><strong>Pendiente de pago a JD: {{d.moneda}} {{d.pendienteJD | number:'1.2-2'}}</strong></p> }
              @for (e of erroresDelDocumento(d); track e) { <div class="error-text">{{e}}</div> }
            </article>
          }
          @if (cambios()) { <div class="importacion-acciones importacion-pendiente"><p>Cambió los datos. Vuelve a revisarlos antes de confirmar.</p><button class="btn btn-primary" type="button" (click)="revisar()" [disabled]="ocupado()">Validar cambios</button></div> }
          @else if (!r.valida) { <p class="error-text">Resuelva los errores y vuelva a revisar. No se ha guardado ninguna venta.</p> }
          @else { <p>Todo está listo. Al confirmar se guardarán las ventas y el pago anterior indicado. No se conoce el costo original de estas ventas: no se usará el costo actual para calcular una ganancia histórica.</p> }
          <button class="btn btn-primary" type="button" (click)="confirmar()" [disabled]="!r.valida || cambios() || ocupado() || incierto()">Confirmar e importar {{r.documentos.length}} ventas anteriores</button>
        }
      </section>
    }
  `,
})
export class ImportarVentas {
  private readonly http = inject(HttpClient); private readonly api = inject(ApiService); private readonly catalogo = inject(ProductoService);
  readonly importado = output<number>(); readonly abierto = signal(false); readonly ocupado = signal(false); readonly guardando = signal(false);
  readonly cambios = signal(false); readonly incierto = signal(false); readonly error = signal<string | null>(null); readonly mensaje = signal<string | null>(null);
  readonly resultados = signal<number[]>([]);
  readonly revision = signal<RevisionVentasAnteriores | null>(null); readonly productos = signal<Producto[]>([]);
  readonly clientesNuevos = computed(() => new Set(this.revision()?.documentos.filter(d => d.clienteNuevo).map(d => d.documentoCliente)).size);
  readonly resumen = computed(() => {
    const grupos = new Map<string, DocumentoAnterior[]>();
    for (const d of this.revision()?.documentos ?? []) grupos.set(d.moneda, [...(grupos.get(d.moneda) ?? []), d]);
    const sumar = (valores: (number | null)[]) => valores.every(v => typeof v === 'number' && Number.isFinite(v) && v >= 0)
      ? valores.reduce<number>((total, valor) => total + Math.round(valor! * 100), 0) / 100 : null;
    return Array.from(grupos, ([moneda, documentos]) => {
      const pendiente = sumar(documentos.map(d => d.pendienteJD));
      const constancias = sumar(documentos.map(d => d.deduccion));
      return { moneda, ventas: documentos.length, total: sumar(documentos.map(d => d.total)),
        cobrado: sumar(documentos.map(d => d.cobradoJD)), pendiente, constancias,
        saldo: pendiente === null || constancias === null ? null : (Math.round(pendiente * 100) + Math.round(constancias * 100)) / 100 };
    });
  });
  archivos: File[] = []; ajustes: AjusteVentaAnterior[] = []; private opcionesRevisadas = '[]';
  private url(accion: string): string { return this.api.buildUrl('/v1/admin/ventas/importacion/' + accion); }
  abrir(): void {
    this.abierto.set(true);
    this.catalogo.listarTodos().subscribe({ next: p => this.productos.set(p), error: () => this.error.set('No se pudo cargar el catálogo. Vuelva a abrir la importación.') });
  }
  cambiado(): void { this.cambios.set(true); }
  erroresDelDocumento(documento: DocumentoAnterior): string[] {
    // La asociación se muestra junto al selector con su valor actual, no con la revisión anterior.
    // Los demás errores del servidor permanecen hasta que se vuelva a validar la carga.
    const asociaciones = new Set(documento.lineas.map((linea, i) =>
      `Línea ${i + 1}: asocie «${linea.nombre}» a un producto del catálogo.`));
    return documento.errores.filter(error => !asociaciones.has(error));
  }
  seleccionar(e: Event): void {
    this.archivos = Array.from((e.target as HTMLInputElement).files ?? []); this.ajustes = []; this.resultados.set([]); this.revision.set(null); this.error.set(null); this.mensaje.set(null); this.incierto.set(false);
    if (this.archivos.length > 100 || this.archivos.reduce((s, f) => s + f.size, 0) > 5 * 1024 * 1024
      || this.archivos.some(f => !/\.(xlsx|xml)$/i.test(f.name)) || (this.archivos.some(f => /\.xlsx$/i.test(f.name)) && this.archivos.length !== 1)) {
      this.error.set('Seleccione un solo Excel .xlsx o hasta 100 XML. Máximo 5 MB en total.'); this.archivos = [];
    }
  }
  private datos(opciones: string): FormData { const f = new FormData(); for (const archivo of this.archivos) f.append('archivos', archivo); f.append('opciones', opciones); return f; }
  revisar(): void {
    if (!this.archivos.length || this.ocupado()) return;
    const opciones = JSON.stringify(this.ajustes); this.ocupado.set(true); this.error.set(null); this.mensaje.set(null); this.incierto.set(false);
    this.http.post<RevisionVentasAnteriores>(this.url('revisar'), this.datos(opciones)).subscribe({ next: r => {
      this.opcionesRevisadas = opciones; this.ajustes = r.documentos.map(d => ({ clave: d.clave, productos: d.lineas.map(l => l.productoId),
        tipoCambio: d.tipoCambio, cobradoJD: d.cobradoJD, fechaCobro: d.fechaCobro, medioPago: d.medioPago, vencimiento: d.vencimiento }));
      this.revision.set(r); this.cambios.set(false); this.ocupado.set(false);
    }, error: e => { this.revision.set(null); this.fallo(e); } });
  }
  confirmar(): void {
    const r = this.revision(); if (!r?.valida || this.cambios() || this.ocupado() || this.incierto()) return;
    this.ocupado.set(true); this.guardando.set(true); this.error.set(null); const datos = this.datos(this.opcionesRevisadas); datos.append('huella', r.huella);
    this.http.post<{ ventas: number; ids: number[] }>(this.url('confirmar'), datos).subscribe({ next: resultado => {
      this.ocupado.set(false); this.guardando.set(false); this.revision.set(null); this.archivos = []; this.ajustes = [];
      this.resultados.set(resultado.ids);
      this.mensaje.set('Se importaron ' + resultado.ventas + ' ventas. Los saldos pendientes están en Cobranza.'); this.importado.emit(resultado.ventas);
    }, error: e => { this.incierto.set(e.status === 0); this.guardando.set(false); this.fallo(e); } });
  }
  descargar(): void {
    if (this.ocupado()) return; this.ocupado.set(true); this.error.set(null);
    this.http.get(this.url('plantilla'), { responseType: 'blob' }).subscribe({ next: blob => {
      const url = URL.createObjectURL(blob); const a = document.createElement('a'); a.href = url; a.download = 'plantilla_ventas_anteriores_simple.xlsx'; a.click(); URL.revokeObjectURL(url); this.ocupado.set(false);
    }, error: e => this.fallo(e) });
  }
  private fallo(e: HttpErrorResponse): void { this.ocupado.set(false); this.error.set(this.incierto() ? 'Se perdió la conexión al confirmar. Revise las ventas y vuelva a revisar los archivos antes de intentar otra carga.' : e.error?.message ?? 'No se pudo procesar la carga. Revise los archivos e intente nuevamente.'); }
}
