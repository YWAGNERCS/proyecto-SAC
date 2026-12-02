import { importeVigente,cantidadConservada,subtotalConservado } from './importes-venta';
describe('Importes vigentes después de una devolución',()=>{
 it('descuenta el aislamiento y conserva solo el aire',()=>expect(importeVigente({estado:'REGISTRADA',total:2139.34,creditoDevoluciones:15.34})).toBeCloseTo(2124,2));
 it('usa el importe exacto calculado por el servidor',()=>expect(importeVigente({estado:'REGISTRADA',total:2139.34,creditoDevoluciones:15.34,importeVigente:2124})).toBe(2124));
 it('una venta anulada no suma importe vigente',()=>expect(importeVigente({estado:'ANULADA',total:2139.34})).toBe(0));
 it('una devolución total deja cero',()=>expect(importeVigente({estado:'REGISTRADA',total:2139.34,creditoDevoluciones:2139.34})).toBe(0));
 const linea={productoNombre:'Aislamiento',cantidad:1,precioUnitario:13,descuentoPorcentaje:0,subtotalDetalle:13,cantidadDevuelta:1,cantidadVigente:0,subtotalVigente:0};
 it('identifica que no conserva la unidad devuelta',()=>expect(cantidadConservada(linea)).toBe(0));
 it('la línea devuelta ya no suma base vigente',()=>expect(subtotalConservado(linea)).toBe(0));
});
