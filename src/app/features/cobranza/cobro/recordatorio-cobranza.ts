import { CuentaPorCobrar } from './cobranza.model';

/** Distingue el dinero que aún se debe de la documentación tributaria pendiente. */
export function textoRecordatorio(c: CuentaPorCobrar): string {
  const moneda = c.moneda === 'DOLARES' ? 'US$' : 'S/';
  const monto = (n: number) => `${moneda} ${Number(n).toFixed(2)}`;
  const documento = c.comprobante ? `del comprobante ${c.comprobante}` : `de la venta #${c.ventaId}`;
  const constancia = c.tipoDeduccion === 'RETENCION' ? 'comprobante de retención' : 'constancia de detracción';
  const inicio = `Hola, ${c.clienteNombre}. Le saludamos de JD Refrigeración. `;
  if (c.netoPorCobrar <= 0 && c.deduccionPendiente > 0) {
    return inicio + `El pago directo a JD ${documento} está cubierto. Solo falta acreditar la ${constancia} por ${monto(c.deduccionPendiente)}. `
      + (c.tipoDeduccion === 'RETENCION' ? 'Por favor, envíenos el comprobante de retención.'
        : 'Si ya realizó el depósito en la cuenta de detracciones de JD en el Banco de la Nación, por favor envíenos la constancia.')
      + ' Gracias.';
  }
  const vencimiento = !c.fechaLimitePago ? '' : c.diasAtraso > 0
    ? ` Venció el ${c.fechaLimitePago} (${c.diasAtraso} día(s) de atraso).` : ` Vence el ${c.fechaLimitePago}.`;
  return inicio + `El pago directo a JD pendiente ${documento} es ${monto(c.netoPorCobrar)}.${vencimiento} `
    + (c.deduccionPendiente > 0 ? `Además, falta acreditar la ${constancia} por ${monto(c.deduccionPendiente)}. ` : '')
    + 'Si ya realizó el pago, por favor envíenos el comprobante. Gracias.';
}
