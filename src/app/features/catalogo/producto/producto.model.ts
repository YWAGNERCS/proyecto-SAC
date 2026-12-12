export interface Producto {
  id: number;
  nombre: string;
  descripcion: string;
  /** Categoría del catálogo (relación Categoría–Producto); null en productos antiguos sin asignar. */
  categoriaId?: number | null;
  categoriaNombre?: string | null;
  sector?: Sector;
  tipoProducto?: TipoProducto;
  areaId?: number | null;
  areaNombre?: string | null;
  mantenimientoPreventivo?: boolean;
  clasificacionDetraccion?: ClasificacionDetraccion | null;
  /** El servidor omite costos y márgenes cuando la cuenta no tiene permiso para consultarlos. */
  costoBase?: number;
  margenPorcentaje?: number;
  /** Precio sin IGV calculado por el backend. */
  precioVenta?: number;
  precioVentaFijo?: number | null;
  costoPendiente?: boolean;
  moneda?: Moneda;
  stockActual?: number | null;
  stockMinimo?: number | null;
  visibleEnCatalogo?: boolean;
  controlStock?: boolean;
  /** Costo de la última compra, sin IGV y en la moneda del producto (null = nunca se compró; auditoría M1). */
  ultimoCostoCompra?: number | null;
  fechaUltimaCompra?: string | null;
}

export type TipoProducto = 'EQUIPO' | 'MATERIAL' | 'SERVICIO';
export interface AreaProducto { id: number; nombre: string; }

export type Sector = 'CLIMATIZACION' | 'REFRIGERACION' | 'VENTILACION_FORZADA' | 'MATERIAL_SERVICIO' | 'SERVICIO';
export type ClasificacionDetraccion = 'MANTENIMIENTO_REPARACION' | 'OTROS_SERVICIOS_EMPRESARIALES' | 'DEMAS_SERVICIOS' | 'CONSTRUCCION' | 'ARRENDAMIENTO' | 'INTERMEDIACION_LABORAL' | 'MOVIMIENTO_CARGA' | 'COMISION_MERCANTIL' | 'FABRICACION_ENCARGO' | 'TRANSPORTE_PERSONAS' | 'BENEFICIO_MINERALES' | 'NO_SUJETO';
export const OTRAS_CLASIFICACIONES:ClasificacionDetraccion[]=['OTROS_SERVICIOS_EMPRESARIALES','DEMAS_SERVICIOS','INTERMEDIACION_LABORAL','MOVIMIENTO_CARGA','COMISION_MERCANTIL','FABRICACION_ENCARGO','TRANSPORTE_PERSONAS','BENEFICIO_MINERALES'];
export type Moneda = 'SOLES' | 'DOLARES';

/** Lo que se envía al crear o editar (refleja ProductoRequestDTO del backend). */
export interface ProductoRequest {
  nombre: string;
  descripcion: string;
  categoriaId: number;
  sector?: Sector;
  tipoProducto?: TipoProducto;
  areaId?: number | null;
  mantenimientoPreventivo?: boolean;
  clasificacionDetraccion?: ClasificacionDetraccion | null;
  costoBase: number | null;
  precioVentaFijo?: number | null;
  margenPorcentaje: number;
  moneda: Moneda;
  stockActual: number | null;
  stockMinimo: number | null;
  visibleEnCatalogo: boolean;
  controlStock?: boolean;
}

export const SECTORES: { valor: Sector; etiqueta: string }[] = [
  { valor: 'CLIMATIZACION', etiqueta: 'Climatización' },
  { valor: 'REFRIGERACION', etiqueta: 'Refrigeración' },
  { valor: 'VENTILACION_FORZADA', etiqueta: 'Ventilación forzada' },
  { valor: 'MATERIAL_SERVICIO', etiqueta: 'Material (con stock)' },
  { valor: 'SERVICIO', etiqueta: 'Servicio (mano de obra)' },
];

/** Acepta también el sector antiguo durante la transición de integraciones. */
export function tipoProducto(p: Producto | Sector | undefined | null): TipoProducto | undefined {
  if (typeof p === 'object' && p) return p.tipoProducto ?? tipoProducto(p.sector);
  if (p === 'MATERIAL_SERVICIO') return 'MATERIAL';
  if (p === 'SERVICIO') return 'SERVICIO';
  return p ? 'EQUIPO' : undefined;
}
export function esEquipo(p: Producto | Sector | undefined | null): boolean {
  return tipoProducto(p) === 'EQUIPO';
}
export function requiereMantenimiento(p: Producto | Sector | undefined | null): boolean {
  if (typeof p === 'object' && p) {
    return esEquipo(p) && (p.mantenimientoPreventivo ?? requiereMantenimiento(p.sector));
  }
  return p === 'CLIMATIZACION' || p === 'REFRIGERACION';
}
export function controlaStock(p: Producto | Sector | undefined | null): boolean {
  return tipoProducto(p) === 'MATERIAL' || (typeof p === 'object' && !!p && esEquipo(p) && p.controlStock === true);
}
export function etiquetaTipo(p: Producto): string {
  return ({ EQUIPO: 'Equipo', MATERIAL: 'Material', SERVICIO: 'Servicio' })[tipoProducto(p) ?? 'EQUIPO'];
}

/** Precio sin IGV del servidor; cálculo local solo para respuestas antiguas sin precioVenta. */
export function precioVenta(p: Producto): number {
  if (p.precioVenta !== null && p.precioVenta !== undefined) return Number(p.precioVenta);
  return Number(p.costoBase) * (1 + Number(p.margenPorcentaje) / 100);
}
