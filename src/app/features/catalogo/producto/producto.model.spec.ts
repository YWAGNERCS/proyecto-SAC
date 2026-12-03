import { Producto, controlaStock, esEquipo, precioVenta, requiereMantenimiento, tipoProducto } from './producto.model';

describe('Precio de venta recibido del servidor', () => {
  it('permite vender sin recibir los costos ni el margen de la cuenta de administrador', () => {
    const p: Producto = { id: 1, nombre: 'Producto de prueba', descripcion: '', precioVenta: 125 };
    expect(precioVenta(p)).toBe(125);
  });
  it('respeta el precio del servidor, incluido cero, aunque haya costos disponibles', () => {
    const p: Producto = { id: 1, nombre: 'Producto de prueba', descripcion: '', costoBase: 100, margenPorcentaje: 25, precioVenta: 130 };
    expect(precioVenta(p)).toBe(130);
    expect(precioVenta({ ...p, precioVenta: 0 })).toBe(0);
  });
  it('conserva compatibilidad con respuestas antiguas que solo incluyen costo y margen', () => {
    expect(precioVenta({ id: 1, nombre: 'Producto de prueba', descripcion: '', costoBase: 100, margenPorcentaje: 25 })).toBe(125);
  });
});

describe('Tipo y área de producto', () => {
  const producto = (campos: Partial<Producto>) => ({ id: 1, nombre: 'Prueba', descripcion: '', costoBase: 10, margenPorcentaje: 25, ...campos }) as Producto;
  it('un material de un área nueva controla stock sin generar mantenimiento', () => {
    const p = producto({ tipoProducto: 'MATERIAL', areaNombre: 'Electricidad', mantenimientoPreventivo: true });
    expect(controlaStock(p)).toBe(true); expect(esEquipo(p)).toBe(false); expect(requiereMantenimiento(p)).toBe(false);
  });
  it('el mantenimiento del equipo es independiente del área', () => {
    const p = producto({ tipoProducto: 'EQUIPO', areaNombre: 'Área nueva', mantenimientoPreventivo: true, sector: 'VENTILACION_FORZADA' });
    expect(esEquipo(p)).toBe(true); expect(requiereMantenimiento(p)).toBe(true); expect(controlaStock(p)).toBe(false);
    expect(requiereMantenimiento({ ...p, mantenimientoPreventivo: false })).toBe(false);
  });
  it('mantiene compatibilidad con los cinco sectores anteriores', () => {
    expect(tipoProducto('CLIMATIZACION')).toBe('EQUIPO');
    expect(tipoProducto('REFRIGERACION')).toBe('EQUIPO');
    expect(esEquipo('VENTILACION_FORZADA')).toBe(true);
    expect(requiereMantenimiento('VENTILACION_FORZADA')).toBe(false);
    expect(controlaStock('MATERIAL_SERVICIO')).toBe(true);
    expect(tipoProducto('SERVICIO')).toBe('SERVICIO');
    expect(controlaStock(null)).toBe(false);
  });
});
