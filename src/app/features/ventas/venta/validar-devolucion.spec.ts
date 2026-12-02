import { validarDevolucion } from './validar-devolucion';
const lineas=[{detalleVentaId:1,descripcion:'Aire acondicionado',disponible:1}];
describe('Validación de devolución parcial',()=>{
 it('explica el caso de 12 unidades cuando solo hay una',()=>expect(validarDevolucion(lineas,{1:12},'Error')).toContain('solo hay 1'));
 it('admite una unidad con motivo',()=>expect(validarDevolucion(lineas,{1:1},'Devolución del equipo')).toBeNull());
 it('pide seleccionar una cantidad',()=>expect(validarDevolucion(lineas,{},'Error')).toContain('al menos'));
 it('pide explicar el motivo',()=>expect(validarDevolucion(lineas,{1:1},' ')).toContain('motivo'));
 for(const n of [-1,0.5,NaN,Infinity]) it(`rechaza cantidad inválida ${n}`,()=>expect(validarDevolucion(lineas,{1:n},'Error')).toContain('entera'));
 it('rechaza una línea agotada',()=>expect(validarDevolucion([{...lineas[0],disponible:0}],{1:1},'Error')).toContain('solo hay 0'));
});
