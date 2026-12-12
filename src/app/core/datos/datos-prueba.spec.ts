import { describe, it, expect } from 'vitest';
import { esDatoPrueba, incluyeDatos } from './datos-prueba';
import { controlaStock } from '../../features/catalogo/producto/producto.model';
describe('Separación de datos y existencias', () => {
 it('solo reconoce marcas explícitas y conserva nombres parecidos', () => {
  for (const n of ['[Prueba] Aire', ' [EJEMPLO] Cliente', 'Empresa Ejemplo Norte S.A.C.']) expect(esDatoPrueba(n)).toBe(true);
  for (const n of ['JD Refrigeración', 'Empresa Ejemplos SAC', 'Pruebas de funcionamiento SAC', null]) expect(esDatoPrueba(n)).toBe(false);
  expect(incluyeDatos('[Prueba] Aire', 'SIN_MARCA')).toBe(false);
  expect(incluyeDatos('JD Refrigeración', 'TODOS')).toBe(true);
 });
 it('distingue equipos de almacén, equipos por pedido y servicios', () => {
  expect(controlaStock({tipoProducto:'EQUIPO', controlStock:true} as any)).toBe(true);
  expect(controlaStock({tipoProducto:'EQUIPO'} as any)).toBe(false);
  expect(controlaStock({tipoProducto:'SERVICIO', controlStock:true} as any)).toBe(false);
  expect(controlaStock('MATERIAL_SERVICIO')).toBe(true);
 });
});
