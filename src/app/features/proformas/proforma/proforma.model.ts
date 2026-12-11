import { Cliente } from '../../clientes/cliente/cliente.model';

export interface DatosCotizacion {
  porcentajeDetraccion?:number|null;
  clasificacionDetraccion?: import('../../catalogo/producto/producto.model').ClasificacionDetraccion | null;
  atencion?: string | null; referencia?: string | null;
  alcance?: string | null; exclusiones?: string | null;
  plazoEntrega?: string | null; plazoEjecucion?: string | null; garantia?: string | null;
  firmante?: string | null; cargo?: string | null; firmaImagen?: string | null; tieneFirma?: boolean;
}

export interface ProformaItemDTO {
  productoId: number;
  cantidad: number;
  /** % negociado de la línea (0 a tope del usuario). */
  descuentoPorcentaje?: number;
  /** Precio editado en la moneda de la proforma (solo sube, con motivo y permiso); sin él, el de catálogo. */
  precioUnitario?: number | null;
  motivoPrecio?: string | null;
  ambiente?: string | null; unidadMedida?: string | null; descripcionAmpliada?: string | null;
}

// Modelo que devuelve el Backend (para la Lista)
export interface ProformaResponse {
  cotizacion?: DatosCotizacion | null;
  condicionesPago?: string | null;
  id: number;
  clienteNombre?: string;
  cliente?: Cliente;
  moneda: string;
  /** Soles por dólar fijado en la proforma (la venta lo hereda). */
  tipoCambio?: number | null;
  diasVigencia?: number;
  estado: string;
  subtotal?: number;
  igv?: number;
  total: number;
  fechaEmision: string;
  /** Venta generada al convertirla (estado CONVERTIDA). */
  ventaId?: number | null;
  enviadoCorreo?: boolean;
  ultimoEstadoCorreo?: string | null;
  ultimoIntentoCorreo?: string | null;
  ultimoDestinatarioCorreo?: string | null;
  enviadoWhatsApp?: boolean;
  items?: { tipoProducto?: 'EQUIPO'|'MATERIAL'|'SERVICIO'; productoNombre: string; cantidad: number; precioUnitario: number; descuentoPorcentaje: number; subtotalItem: number;
    /** Equipo de climatización o refrigeración: al convertir se ofrece la rutina de mantenimiento. */
    requiereMantenimiento?: boolean;
    /** Precio editado al cotizar (auditoría M1): el de catálogo, quién y por qué; null = de catálogo. */
    precioCatalogo?: number | null; precioEditadoPor?: string | null; motivoPrecio?: string | null;
    ambiente?: string | null; unidadMedida?: string | null; descripcionAmpliada?: string | null }[];
}

/** Resultado de "Enviar": SIMULADO = WhatsApp aún no se envía de verdad (solo queda registrado). */
export interface ResultadoEnvio {
  whatsapp: 'SIMULADO' | 'SIN_TELEFONO' | 'NO_SOLICITADO';
  correo: 'ENVIADO' | 'ENVIADO_SIN_PDF' | 'FALLO' | 'SIN_CORREO' | 'NO_SOLICITADO';
  mensaje: string;
}

// Modelo que recibe el Backend (para Crear/Editar)
export interface ProformaRequest {
  cotizacion?: DatosCotizacion | null;
  condicionesPago?: string | null;
  clienteId: number | null;
  moneda: string;
  diasVigencia: number;
  items: ProformaItemDTO[];
  /** Soles por dólar para convertir productos en otra moneda (queda fijo en la proforma). */
  tipoCambio?: number | null;
}
