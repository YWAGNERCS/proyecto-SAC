import { textoRecordatorio } from './recordatorio-cobranza';
import { CuentaPorCobrar } from './cobranza.model';
const cuenta: CuentaPorCobrar = {ventaId:891,clienteId:364,clienteNombre:'Prueba',comprobante:'F001-46',
  fechaVenta:'2026-12-03',fechaLimitePago:'2027-01-02',diasAtraso:0,moneda:'SOLES',total:2950,cobrado:2596,
  saldo:354,netoPorCobrar:0,deduccionPendiente:354,tipoDeduccion:'DETRACCION',montoDeduccion:354};
describe('Recordatorios de cobranza', () => {
  it('pide la constancia y no otro pago cuando JD ya cobró su parte', () => {
    const texto = textoRecordatorio(cuenta);
    expect(texto).toContain('Solo falta acreditar la constancia de detracción por S/ 354.00');
    expect(texto).toContain('Banco de la Nación');
    expect(texto).not.toContain('pago directo a JD pendiente');
  });
  it('separa ambos pendientes y conserva el vencimiento del pago directo', () => {
    const texto = textoRecordatorio({...cuenta,netoPorCobrar:100,saldo:454});
    expect(texto).toContain('pago directo a JD pendiente del comprobante F001-46 es S/ 100.00');
    expect(texto).toContain('constancia de detracción por S/ 354.00');
    expect(texto).not.toContain('S/ 454.00');
  });
  it('usa el comprobante de retención y no inventa fechas ni depósitos bancarios', () => {
    const texto = textoRecordatorio({...cuenta,tipoDeduccion:'RETENCION',fechaLimitePago:null,moneda:'DOLARES'});
    expect(texto).toContain('comprobante de retención por US$ 354.00');
    expect(texto).not.toContain('Banco de la Nación');
    expect(texto).not.toContain('null');
  });
});
