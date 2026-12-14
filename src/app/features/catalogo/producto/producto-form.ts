import { CambiosSinGuardarDirective } from '../../../core/layout/cambios-sin-guardar';
import { SelectBuscableDirective } from '../../../core/layout/select-buscable';
import { Component, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { toSignal } from '@angular/core/rxjs-interop';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ProductoService } from './producto-service';
import { ClasificacionDetraccion, Moneda, ProductoRequest, AreaProducto, TipoProducto, Sector, tipoProducto, requiereMantenimiento, controlaStock } from './producto.model';
import { CategoriaService } from '../categoria/categoria-service';
import { AreaProductoService } from './area-producto-service';
import { Categoria } from '../categoria/categoria.model';
import { IconoComponent } from '../../../core/layout/icono';

@Component({
  selector: 'app-producto-form',
  imports: [CambiosSinGuardarDirective,SelectBuscableDirective, IconoComponent, ReactiveFormsModule, RouterLink, DecimalPipe],
  templateUrl: './producto-form.html',
  styleUrl: './producto-form.css',
})
export class ProductoForm {
  private formularioGuardado = false;
  hayCambiosSinGuardar(): boolean { return !this.formularioGuardado && (this.form.dirty || this.nuevaArea.dirty); }

  private readonly fb = inject(FormBuilder);
  private readonly productoService = inject(ProductoService);
  private readonly categoriaService = inject(CategoriaService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  private readonly areaService = inject(AreaProductoService);
  protected readonly areas = signal<AreaProducto[]>([]);
  protected readonly mostrarNuevaArea = signal(false);
  protected readonly creandoArea = signal(false);
  protected readonly errorArea = signal<string | null>(null);
  protected readonly nuevaArea = this.fb.nonNullable.control('', [Validators.required, Validators.maxLength(80)]);
  private sectorAnterior: Sector | undefined;

  protected readonly precioFijoActivo = signal(false);
  protected readonly id = signal<number | null>(null);
  protected readonly categorias = signal<Categoria[]>([]);
  protected readonly error = signal<string | null>(null);
  protected readonly loading = signal(false);
  protected readonly errorCarga = signal(false);
  protected readonly publicacionHabilitada = signal(false);
  /** Última compra del producto (auditoría M1): costo sin IGV y fecha, para decidir si se cambia el precio. */
  protected readonly ultimaCompra = signal<{ costo: number; fecha: string | null } | null>(null);

  protected readonly form = this.fb.group({
    nombre: this.fb.nonNullable.control('', [Validators.required, Validators.maxLength(150)]),
    descripcion: this.fb.nonNullable.control('', [Validators.maxLength(500)]),
    categoriaId: this.fb.control<number | null>(null, [Validators.required]),
    tipoProducto: this.fb.control<TipoProducto | null>(null, [Validators.required]),
    areaId: this.fb.control<number | null>(null, [Validators.required]),
    mantenimientoPreventivo: this.fb.nonNullable.control(true),
    clasificacionDetraccion: this.fb.control<ClasificacionDetraccion | null>(null),
    moneda: this.fb.nonNullable.control<Moneda>('SOLES'),
    precioVentaFijo: this.fb.control<number | null>(null, [Validators.min(0)]),
    costoBase: this.fb.control<number | null>(null, [Validators.required, Validators.min(0)]),
    margenPorcentaje: this.fb.control<number | null>(25, [Validators.required, Validators.min(0)]),
    stockActual: this.fb.control<number | null>(0, [Validators.min(0)]),
    stockMinimo: this.fb.control<number | null>(0, [Validators.min(0)]),
    visibleEnCatalogo: this.fb.nonNullable.control(false),
    controlStock: this.fb.nonNullable.control(false),
  });

  private readonly valor = toSignal(this.form.valueChanges, { initialValue: this.form.getRawValue() });

  /** Vista previa: el backend calcula el mismo precio (costo + margen) al guardar. */
  protected readonly precioVenta = computed(() => {
    const v = this.valor();
    if (v.precioVentaFijo !== null && v.precioVentaFijo !== undefined) return v.precioVentaFijo;
    return Number(v.costoBase ?? 0) * (1 + Number(v.margenPorcentaje ?? 0) / 100);
  });
  protected readonly simbolo = computed(() => (this.valor().moneda === 'DOLARES' ? 'US$' : 'S/'));
  protected readonly esServicio = computed(() => this.valor().tipoProducto === 'SERVICIO');
  protected readonly esMaterial = computed(() => this.valor().tipoProducto === 'MATERIAL');
  protected readonly controlaExistencias = computed(() => this.esMaterial() || (this.valor().tipoProducto === 'EQUIPO' && this.valor().controlStock));

  constructor() {
    this.productoService.estadoCatalogoPublico().subscribe({next: c => this.publicacionHabilitada.set(c.habilitado), error: () => {}});
    this.areaService.listar().subscribe({
      next: data => this.areas.set(data),
      error: () => this.error.set('No se pudieron cargar las áreas. Recargue la página antes de guardar.'),
    });
    this.categoriaService.listar().subscribe({
      next: (data) => this.categorias.set(data),
      error: () => this.error.set('No se pudieron cargar las categorías.'),
    });

    const idParam = this.route.snapshot.paramMap.get('id');
    if (idParam) {
      const id = Number(idParam);
      this.id.set(id);
      this.loading.set(true);
      this.productoService.obtener(id).subscribe({
        next: (p) => {
          this.sectorAnterior = p.sector;
          if (p.precioVentaFijo != null) {
            this.precioFijoActivo.set(true);
            this.form.controls.precioVentaFijo.setValidators([Validators.required, Validators.min(0)]);
            this.form.controls.precioVentaFijo.updateValueAndValidity();
            this.form.controls.costoBase.setValidators([Validators.min(0)]);
            this.form.controls.costoBase.updateValueAndValidity();
          }
          this.form.patchValue({
            nombre: p.nombre,
            descripcion: p.descripcion ?? '',
            categoriaId: p.categoriaId ?? null,
            tipoProducto: tipoProducto(p) ?? null,
            areaId: p.areaId ?? null,
            mantenimientoPreventivo: requiereMantenimiento(p),
            clasificacionDetraccion: p.clasificacionDetraccion ?? null,
            moneda: p.moneda ?? 'SOLES',
            costoBase: p.costoPendiente ? null : (p.costoBase ?? null),
            precioVentaFijo: p.precioVentaFijo ?? null,
            margenPorcentaje: p.margenPorcentaje,
            stockActual: p.stockActual ?? 0,
            stockMinimo: p.stockMinimo ?? 0,
            visibleEnCatalogo: p.visibleEnCatalogo ?? false,
            controlStock: controlaStock(p),
          });
          if (p.ultimoCostoCompra !== null && p.ultimoCostoCompra !== undefined) {
            const f = p.fechaUltimaCompra;
            this.ultimaCompra.set({ costo: Number(p.ultimoCostoCompra), fecha: f ? `${f.slice(8, 10)}/${f.slice(5, 7)}/${f.slice(0, 4)}` : null });
          }
          // Un producto antiguo sin categoría se marca para que el usuario la elija
          if (!p.categoriaId) this.form.controls.categoriaId.markAsTouched();
          this.loading.set(false);
        },
        error: () => {
          this.errorCarga.set(true);
          this.error.set('No se pudo cargar el producto.');
          this.loading.set(false);
        },
      });
    }
  }

  crearArea(): void {
    if (this.creandoArea()) return;
    this.nuevaArea.setValue(this.nuevaArea.value.trim().replace(/\s+/g, ' '));
    if (this.nuevaArea.invalid) {
      this.nuevaArea.markAsTouched();
      return;
    }
    this.errorArea.set(null);
    this.creandoArea.set(true);
    this.areaService.crear(this.nuevaArea.value).subscribe({
      next: area => {
        this.areas.update(actuales => [...actuales, area].sort((a, b) => a.nombre.localeCompare(b.nombre)));
        this.form.controls.areaId.setValue(area.id);
        this.form.controls.areaId.markAsDirty();
        this.nuevaArea.reset();
        this.mostrarNuevaArea.set(false);
        this.creandoArea.set(false);
      },
      error: (err: HttpErrorResponse) => {
        this.errorArea.set(err.error?.message ?? 'No se pudo crear el área. Intente nuevamente.');
        this.creandoArea.set(false);
      },
    });
  }

  calcularConMargen(): void {
    this.precioFijoActivo.set(false);
    this.form.controls.precioVentaFijo.setValidators([Validators.min(0)]);
    this.form.controls.precioVentaFijo.updateValueAndValidity();
    this.form.controls.precioVentaFijo.setValue(null);
    this.form.controls.costoBase.setValidators([Validators.required, Validators.min(0)]);
    this.form.controls.costoBase.updateValueAndValidity();
  }

  guardar(): void {
    if (this.loading() || this.errorCarga() || this.creandoArea()) return;
    this.error.set(null);

    const nombre = this.form.controls.nombre;
    nombre.setValue(nombre.value.trim());
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    const v = this.form.getRawValue();
    if (v.costoBase == null && v.precioVentaFijo == null) {
      this.error.set('Indique el costo o el precio de venta fijo.'); return;
    }
    const material = v.tipoProducto === 'MATERIAL' || (v.tipoProducto === 'EQUIPO' && v.controlStock);
    const request: ProductoRequest = {
      nombre: v.nombre,
      descripcion: v.descripcion,
      categoriaId: Number(v.categoriaId),
      sector: this.sectorAnterior,
      tipoProducto: v.tipoProducto!,
      areaId: v.areaId,
      mantenimientoPreventivo: v.tipoProducto === 'EQUIPO' && v.mantenimientoPreventivo,
      clasificacionDetraccion: v.tipoProducto === 'SERVICIO' ? v.clasificacionDetraccion : null,
      moneda: v.moneda,
      costoBase: v.costoBase == null ? null : Number(v.costoBase),
      precioVentaFijo: v.precioVentaFijo,
      margenPorcentaje: Number(v.margenPorcentaje),
      controlStock: material,
      // Las cantidades iniciales se registran solo al crear; después, mediante movimientos.
      stockActual: material ? Number(v.stockActual ?? 0) : 0,
      stockMinimo: material ? Number(v.stockMinimo ?? 0) : 0,
      visibleEnCatalogo: v.visibleEnCatalogo,
    };

    const id = this.id();
    const peticion = id ? this.productoService.actualizar(id, request) : this.productoService.crear(request);
    this.loading.set(true);
    peticion.subscribe({
      next: () => { this.formularioGuardado = true; this.router.navigate(['/catalogo/productos']); },
      error: (err: HttpErrorResponse) => {
        this.loading.set(false);
        this.error.set(this.mensajeDeError(err));
      },
    });
  }

  private mensajeDeError(err: HttpErrorResponse): string {
    const detalle = err.error?.message ?? '';
    switch (err.status) {
      case 0:
        return 'No se pudo conectar con el servidor.';
      case 400: {
        const errores = err.error?.errores as Record<string, string> | undefined;
        return errores ? `Datos inválidos: ${Object.values(errores).join(' · ')}` : `Datos inválidos: ${detalle}`;
      }
      case 404:
        return `${detalle}. Puede que se haya eliminado; recargue la página.`;
      case 409:
        return detalle || 'No se pudo cambiar el producto. Revisa su historial.';
      default:
        return 'No se pudo guardar el producto.';
    }
  }

  protected mensajeValidacion(campo: keyof typeof this.form.controls): string {
    const control = this.form.controls[campo];
    if (!control.touched) return '';
    if (control.hasError('required')) return 'Este campo es obligatorio.';
    if (control.hasError('maxlength')) return `Máximo ${control.getError('maxlength').requiredLength} caracteres.`;
    if (control.hasError('min')) return 'No puede ser negativo.';
    return '';
  }
}
