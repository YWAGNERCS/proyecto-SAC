import { Component, inject, output, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { ApiService } from '../../../core/services/api-service';

export interface RevisionCatalogo {
  huella: string; valida: boolean; categoriasNuevas: string[]; areasNuevas: string[]; costosPendientes: number;
  filas: { fila: number; nombre: string; categoria: string; tipo: string; area: string; moneda: string;
    precio: number | null; costo: number | null; errores: string[] }[];
}
@Component({
  selector: 'app-importar-catalogo', imports: [DecimalPipe],
  template: `
    <button type="button" class="btn btn-primary mb-3" (click)="abierto.set(!abierto())" [disabled]="ocupado()">Importar desde Excel</button>
    @if (abierto()) {
      <section class="card mb-3" style="padding: 20px;" aria-label="Importar catálogo">
        <h3>Subir productos y servicios</h3>
        <p>Descargue la plantilla, llénela y suba el archivo. Primero revisaremos los datos.</p>
        <div class="d-flex gap-3 mb-3" style="flex-wrap: wrap; align-items: center;">
          <button type="button" class="btn btn-secondary" (click)="descargar()" [disabled]="ocupado()">1. Descargar plantilla</button>
          <label for="excelCatalogo">2. Seleccionar Excel (.xlsx, hasta 5 MB)</label>
          <input id="excelCatalogo" type="file" accept=".xlsx" (change)="seleccionar($event)" [disabled]="ocupado()" />
          <button type="button" class="btn btn-primary" (click)="revisar()" [disabled]="!archivo || ocupado()">3. Revisar archivo</button>
        </div>
        <p>Los precios se conservan en PEN o USD, sin IGV. El costo es opcional. Los materiales ingresan con stock 0.</p>
        @if (error()) { <div class="alert alert-danger" role="alert">{{ error() }}</div> }
        @if (mensaje()) { <div class="alert alert-info" role="status">{{ mensaje() }}</div> }
        @if (ocupado()) { <p role="status">{{ guardando() ? 'Guardando productos…' : 'Procesando archivo…' }}</p> }
        @if (revision(); as r) {
          <h4>Revisión: {{ r.filas.length }} productos</h4>
          <p>Categorías nuevas: {{ r.categoriasNuevas.join(', ') || 'ninguna' }}.<br />Áreas nuevas: {{ r.areasNuevas.join(', ') || 'ninguna' }}.</p>
          @if (r.costosPendientes) { <p>{{ r.costosPendientes }} productos quedarán con costo pendiente. Complete el costo después en Catálogo o registre su compra.</p> }
          <div style="overflow: auto; max-height: 420px;">
            <table class="table"><thead><tr><th>Fila</th><th>Nombre</th><th>Categoría / área</th><th>Tipo</th><th>Moneda</th><th>Precio sin IGV</th><th>Costo sin IGV</th><th>Revisión</th></tr></thead>
              <tbody>@for (f of r.filas; track f.fila) {
                <tr><td>{{ f.fila }}</td><td>{{ f.nombre }}</td><td>{{ f.categoria }} / {{ f.area }}</td><td>{{ f.tipo }}</td><td>{{ f.moneda }}</td>
                  <td>{{ f.precio | number:'1.2-2' }}</td><td>{{ f.costo === null ? 'Pendiente' : (f.costo | number:'1.2-2') }}</td>
                  <td>@for (e of f.errores; track e) { <div class="error-text">{{ e }}</div> } @if (!f.errores.length) { Listo para crear }</td></tr>
              }</tbody></table>
          </div>
          @if (!r.valida) { <p class="error-text">Corrija las filas indicadas y vuelva a subir el archivo. Aún no se ha guardado nada.</p> }
          @else { <p>Al confirmar se crearán estos productos y las categorías y áreas nuevas indicadas arriba.</p> }
          <button type="button" class="btn btn-primary" (click)="confirmar()" [disabled]="!r.valida || ocupado() || incierto()">Confirmar e importar {{ r.filas.length }} productos</button>
        }
      </section>
    }
  `,
})
export class ImportarCatalogo {
  private readonly http = inject(HttpClient);
  private readonly api = inject(ApiService);
  readonly importado = output<number>();
  readonly abierto = signal(false);
  readonly ocupado = signal(false);
  readonly guardando = signal(false);
  readonly incierto = signal(false);
  readonly revision = signal<RevisionCatalogo | null>(null);
  readonly error = signal<string | null>(null);
  readonly mensaje = signal<string | null>(null);
  archivo: File | null = null;
  private url(accion: string): string { return this.api.buildUrl('/v1/admin/productos/importacion/' + accion); }
  seleccionar(evento: Event): void {
    this.archivo = (evento.target as HTMLInputElement).files?.[0] ?? null;
    this.revision.set(null); this.error.set(null); this.mensaje.set(null); this.incierto.set(false);
    if (this.archivo && (!this.archivo.name.toLowerCase().endsWith('.xlsx') || this.archivo.size > 5 * 1024 * 1024)) {
      this.error.set('Seleccione un Excel .xlsx de hasta 5 MB.'); this.archivo = null;
    }
  }
  descargar(): void {
    if (this.ocupado()) return;
    this.ocupado.set(true); this.error.set(null);
    this.http.get(this.url('plantilla'), { responseType: 'blob' }).subscribe({
      next: blob => {
        const enlace = document.createElement('a'); const url = URL.createObjectURL(blob);
        enlace.href = url; enlace.download = 'plantilla_catalogo.xlsx'; enlace.click(); URL.revokeObjectURL(url);
        this.ocupado.set(false);
      }, error: () => { this.ocupado.set(false); this.error.set('No se pudo descargar la plantilla.'); },
    });
  }
  revisar(): void {
    if (!this.archivo || this.ocupado()) return;
    this.ocupado.set(true); this.revision.set(null); this.error.set(null); this.mensaje.set(null); this.incierto.set(false);
    const datos = new FormData(); datos.append('archivo', this.archivo);
    this.http.post<RevisionCatalogo>(this.url('revisar'), datos).subscribe({
      next: r => { this.revision.set(r); this.ocupado.set(false); },
      error: e => this.fallo(e),
    });
  }
  confirmar(): void {
    const revision = this.revision();
    if (!this.archivo || !revision?.valida || this.ocupado() || this.incierto()) return;
    const datos = new FormData(); datos.append('archivo', this.archivo); datos.append('huella', revision.huella);
    this.ocupado.set(true); this.guardando.set(true); this.error.set(null);
    this.http.post<{ creados: number }>(this.url('confirmar'), datos).subscribe({
      next: r => {
        this.ocupado.set(false); this.guardando.set(false); this.revision.set(null); this.archivo = null;
        this.mensaje.set('Se importaron ' + r.creados + ' productos.'); this.importado.emit(r.creados);
      }, error: e => { this.incierto.set(e.status === 0); this.guardando.set(false); this.fallo(e); },
    });
  }
  private fallo(e: HttpErrorResponse): void {
    this.ocupado.set(false);
    this.error.set(this.incierto() ? 'Se perdió la conexión al confirmar. Revise el catálogo y vuelva a revisar el archivo antes de intentar otra importación.'
      : e.error?.message ?? 'No se pudo procesar el archivo. Vuelva a revisarlo.');
  }
}
