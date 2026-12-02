import { claseCobro } from './estado-devolucion';
import { etiquetaCobro,totalmenteDevuelta } from './estado-devolucion';
describe('Estado comercial de una devolución',()=>{
 it('distingue saldo compensado de pago recibido',()=>expect(etiquetaCobro({total:2124,creditoDevoluciones:2124,estadoPago:'PAGADO'})).toBe('Sin saldo: compensado por devolución'));
 it('no presenta una devolución parcial como total',()=>expect(totalmenteDevuelta({total:2124,creditoDevoluciones:1062})).toBe(false));
 it('conserva el pago sin notas',()=>expect(etiquetaCobro({total:2124,estadoPago:'PAGADO'})).toBe('PAGADO'));
 it('identifica pago y devolución combinados',()=>expect(etiquetaCobro({total:2124,creditoDevoluciones:1000,estadoPago:'PAGADO'})).toContain('incluye devolución'));
});

describe('Colores de cobro con devoluciones',()=>{
 it('distingue una devolución total de un pago recibido',()=>expect(claseCobro({total:118,creditoDevoluciones:118,estadoPago:'PAGADO'})).toBe('badge-neutral'));
 it('distingue el saldo compensado de los cobros normales',()=>expect(claseCobro({total:118,creditoDevoluciones:18,estadoPago:'PAGADO'})).toBe('badge-info'));
 it('conserva el estado completado para un pago sin devoluciones',()=>expect(claseCobro({total:118,creditoDevoluciones:0,estadoPago:'PAGADO'})).toBe('badge-success'));
});
