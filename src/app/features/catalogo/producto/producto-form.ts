import { SelectBuscableDirective } from '../../../core/layout/select-buscable';
import { Component, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { toSignal } from '@angular/core/rxjs-interop';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ProductoService } from './producto-service';
import { ClasificacionDetraccion, Moneda, ProductoRequest, AreaProducto, TipoProducto, Sector, tipoProducto, requiereMantenimiento } from './producto.model';
import { CategoriaService } from '../categoria/categoria-service';
import { AreaProductoService } from './area-producto-service';
import { Categoria } from '../categoria/categoria.model';
import { IconoComponent } from '../../../core/layout/icono';

@Component({
  selector: 'app-producto-form',
  imports: [SelectBuscableDirective, IconoComponent, ReactiveFormsModule, RouterLink, DecimalPipe],
  templateUrl: './producto-form.html',
  styleUrl: './producto-form.css',
})
export class ProductoForm {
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

  protected readonly id = signal<number | null>(null);
  protected readonly categorias = signal<Categoria[]>([]);
  protected readonly error = signal<string | null>(null);
  protected readonly loading = signal(false);
  protected readonly errorCarga = signal(false);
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
    costoBase: this.fb.control<number | null>(null, [Validators.required, Validators.min(0)]),
    margenPorcentaje: this.fb.control<number | null>(25, [Validators.required, Validators.min(0)]),
    stockActual: this.fb.control<number | null>(0, [Validators.min(0)]),
    stockMinimo: this.fb.control<number | null>(0, [Validators.min(0)]),
    visibleEnCatalogo: this.fb.nonNullable.control(true),
  });

  private readonly valor = toSignal(this.form.valueChanges, { initialValue: this.form.getRawValue() });

  /** Vista previa: el backend calcula el mismo precio (costo + margen) al guardar. */
  protected readonly precioVenta = computed(() => {
    const v = this.valor();
    return Number(v.costoBase ?? 0) * (1 + Number(v.margenPorcentaje ?? 0) / 100);
  });
  protected readonly simbolo = computed(() => (this.valor().moneda === 'DOLARES' ? 'US$' : 'S/'));
  protected readonly esServicio = computed(() => this.valor().tipoProducto === 'SERVICIO');
  protected readonly etiquetaDetraccion = computed(() => {
    const clasificacion = this.valor().clasificacionDetraccion;
    switch (clasificacion) {
      case 'MANTENIMIENTO_REPARACION':
      case 'OTROS_SERVICIOS_EMPRESARIALES':
      case 'DEMAS_SERVICIOS': return 'Detracción (12 %)';
      case 'CONSTRUCCION': return 'Detracción (4 %)';
      case 'ARRENDAMIENTO': return 'Detracción (10 %)';
      case 'NO_SUJETO': return 'Detracción (no aplica)';
      default: return 'Detracción';
    }
  });
  protected readonly ayudaDetraccion = computed(() => {
    switch (this.valor().clasificacionDetraccion) {
      case 'MANTENIMIENTO_REPARACION': return {
        descripcion: 'Para trabajos de mantenimiento o reparación de equipos, por ejemplo, mantenimiento preventivo de aire acondicionado.',
        oficial: '020 · Mantenimiento y reparación de bienes muebles',
      };
      case 'OTROS_SERVICIOS_EMPRESARIALES': return {
        descripcion: 'Para servicios profesionales que ya fueron identificados dentro de esta categoría. Si no conoce la clasificación del trabajo, deje la opción para revisar.',
        oficial: '022 · Otros servicios empresariales',
      };
      case 'DEMAS_SERVICIOS': return {
        descripcion: 'Para un servicio que fue revisado y corresponde a esta categoría. No la elija solamente porque el trabajo no aparece en la lista.',
        oficial: '037 · Demás servicios gravados con IGV',
      };
      case 'CONSTRUCCION': return {
        descripcion: 'Para un trabajo confirmado como contrato de construcción. Una instalación de equipo no se clasifica aquí automáticamente.',
        oficial: '030 · Contratos de construcción',
      };
      case 'ARRENDAMIENTO': return {
        descripcion: 'Para el alquiler de bienes, por ejemplo, un equipo. El equipo se alquila; no se está vendiendo.',
        oficial: '019 · Arrendamiento de bienes',
      };
      case 'NO_SUJETO': return {
        descripcion: 'Use esta opción cuando se haya confirmado que el servicio no está sujeto a detracción. Si todavía hay dudas, seleccione “No estoy seguro”.',
        oficial: 'Servicio no sujeto a detracción',
      };
      default: return {
        descripcion: 'Puede guardar el servicio y revisar su detracción con Lucy antes de facturarlo. Esta opción no significa que esté exonerado.',
        oficial: '',
      };
    }
  });
  protected readonly esMaterial = computed(() => this.valor().tipoProducto === 'MATERIAL');

  constructor() {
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
          this.form.patchValue({
            nombre: p.nombre,
            descripcion: p.descripcion ?? '',
            categoriaId: p.categoriaId ?? null,
            tipoProducto: tipoProducto(p) ?? null,
            areaId: p.areaId ?? null,
            mantenimientoPreventivo: requiereMantenimiento(p),
            clasificacionDetraccion: p.clasificacionDetraccion ?? null,
            moneda: p.moneda ?? 'SOLES',
            costoBase: p.costoBase,
            margenPorcentaje: p.margenPorcentaje,
            stockActual: p.stockActual ?? 0,
            stockMinimo: p.stockMinimo ?? 0,
            visibleEnCatalogo: p.visibleEnCatalogo ?? true,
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
    const material = v.tipoProducto === 'MATERIAL';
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
      costoBase: Number(v.costoBase),
      margenPorcentaje: Number(v.margenPorcentaje),
      // Los equipos no controlan stock: se guarda en 0
      stockActual: material ? Number(v.stockActual ?? 0) : 0,
      stockMinimo: material ? Number(v.stockMinimo ?? 0) : 0,
      visibleEnCatalogo: v.visibleEnCatalogo,
    };

    const id = this.id();
    const peticion = id ? this.productoService.actualizar(id, request) : this.productoService.crear(request);
    this.loading.set(true);
    peticion.subscribe({
      next: () => this.router.navigate(['/catalogo/productos']),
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
