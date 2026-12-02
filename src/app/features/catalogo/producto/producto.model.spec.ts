import { Producto, controlaStock, esEquipo, requiereMantenimiento, tipoProducto } from './producto.model';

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
