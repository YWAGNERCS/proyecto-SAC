import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { CobranzaListComponent } from './cobranza-list';
import { CobranzaService } from './cobranza-service';
import { Cobro, CuentaPorCobrar } from './cobranza.model';
import { ClienteService } from '../../clientes/cliente/cliente-service';
import { AuthService } from '../../../core/auth/auth.service';

const soloConstancia: CuentaPorCobrar = {
  ventaId: 891, comprobante: 'F001-46', clienteId: 364, clienteNombre: 'Cliente de prueba',
  fechaVenta: '2026-12-03', fechaLimitePago: '2027-01-02', diasAtraso: 0, moneda: 'SOLES',
  total: 2950, cobrado: 2596, saldo: 354, tipoDeduccion: 'DETRACCION', montoDeduccion: 354,
  deduccionPendiente: 354, netoPorCobrar: 0,
  cuotas: [{numero: 1, vencimiento: '2027-01-02', monto: 2596, ajuste: 0, pagado: 2596, pendiente: 0, estado: 'PAGADO'}],
};

async function preparar(cuentas: CuentaPorCobrar[] = [soloConstancia], recordatorios:any[] = []) {
  TestBed.configureTestingModule({ providers: [
    provideRouter([]),
    { provide: AuthService, useValue: { puede: () => true } },
    { provide: ClienteService, useValue: { listarTodos: () => of([]) } },
    { provide: CobranzaService, useValue: {
      porCobrar: () => of(cuentas), historial: () => of([]), devoluciones: () => of([]),
      ultimosRecordatorios: () => of(recordatorios),
    } },
  ] });
  const fixture = TestBed.createComponent(CobranzaListComponent);
  await fixture.whenStable();
  return {fixture, pagina: fixture.componentInstance};
}

describe('Pago a JD y constancias por acreditar', () => {
  it('muestra correo y WhatsApp por separado con usuario, fecha e historial',async()=>{
    const base={ventaId:891,id:'correo',estado:'ACEPTADO_SMTP',canal:'CORREO',fecha:'2026-12-12T10:30:00',solicitadoPor:'Lucy'};
    const {fixture,pagina}=await preparar([soloConstancia],[base,{...base,id:'wa',estado:'PREPARADO_WHATSAPP',canal:'WHATSAPP',solicitadoPor:'Lisandro'}]);
    const texto=fixture.nativeElement.textContent;
    expect(texto).toContain('Correo aceptado por el servidor');expect(texto).toContain('envío sin confirmar');
    expect(texto).toContain('Lucy');expect(texto).toContain('Lisandro');expect(texto).toContain('Ver historial');
    pagina.abrirRecordatorio(891,true);expect(pagina.soloHistorialRecordatorio()).toBe(true);
  });
  it('permite abrir Recordar aunque el cliente no tenga teléfono',async()=>{
    const {fixture}=await preparar();
    const boton=Array.from(fixture.nativeElement.querySelectorAll('button')).find((b:any)=>b.textContent.includes('Recordar')) as HTMLButtonElement;
    expect(boton).toBeTruthy();expect(boton.disabled).toBe(false);
  });
  it('separa los saldos sin mezclar soles y dólares ni contar dos veces la detracción', async () => {
    const {pagina} = await preparar([
      soloConstancia,
      {...soloConstancia, ventaId: 892, saldo: 100, netoPorCobrar: 100, deduccionPendiente: 0, tipoDeduccion: 'NINGUNA'},
      {...soloConstancia, ventaId: 893, moneda: 'DOLARES', saldo: 118, netoPorCobrar: 103.84, deduccionPendiente: 14.16},
    ]);
    expect(pagina.totalMoneda('SOLES', 'pagoJD')).toBe(100);
    expect(pagina.totalMoneda('SOLES', 'constancias')).toBe(354);
    expect(pagina.totalMoneda('SOLES', 'porCobrar')).toBe(454);
    expect(pagina.totalMoneda('DOLARES', 'pagoJD')).toBeCloseTo(103.84);
    expect(pagina.totalMoneda('DOLARES', 'constancias')).toBeCloseTo(14.16);
    expect(pagina.cuentasPagoJD()).toBe(2);
    expect(pagina.cuentasConstancia()).toBe(2);
  });

  it('permite ver solo pagos a JD o solo constancias desde las tarjetas', async () => {
    const {pagina, fixture} = await preparar([soloConstancia,
      {...soloConstancia, ventaId: 892, saldo: 100, netoPorCobrar: 100, deduccionPendiente: 0}]);
    const botones = Array.from(fixture.nativeElement.querySelectorAll('.kpi-c')) as HTMLButtonElement[];
    botones.find(b => b.textContent?.includes('Pago pendiente a JD'))!.click();
    await fixture.whenStable();
    expect(pagina.cuentasFiltradas().map(c => c.ventaId)).toEqual([892]);
    botones.find(b => b.textContent?.includes('Constancias por acreditar'))!.click();
    await fixture.whenStable();
    expect(pagina.cuentasFiltradas().map(c => c.ventaId)).toEqual([891]);
    pagina.mostrarPendientes('TODOS');
    expect(pagina.cuentasFiltradas()).toHaveLength(2);
  });

  it('no presenta las constancias ni los cobros anulados como dinero recibido por JD', async () => {
    const {pagina} = await preparar();
    const cobro: Cobro = {id: 1, clienteId: 364, clienteNombre: 'Prueba', fecha: pagina.hoy, moneda: 'SOLES',
      metodoPago: 'TRANSFERENCIA', montoTotal: 2596, referencia: null, notas: null, abonos: [],
      estado: 'VIGENTE', registradoPor: 'prueba', fechaAnulacion: null, motivoAnulacion: null, anuladoPor: null};
    pagina.cobros.set([cobro, {...cobro, id: 2, metodoPago: 'DETRACCION', montoTotal: 354},
      {...cobro, id: 3, metodoPago: 'RETENCION', montoTotal: 30}, {...cobro, id: 4, estado: 'ANULADO'},
      {...cobro, id: 5, moneda: 'DOLARES', montoTotal: 10}]);
    expect(pagina.cobradoMes()).toEqual({cantidad: 2, soles: 2596, dolares: 10});
  });
});

describe('Cuotas cubiertas y constancia pendiente', () => {
  it('en las tarjetas mantiene visible la detracción pendiente y abre su registro, sin pedir otro pago a JD', async () => {
    const {fixture, pagina} = await preparar();
    const tarjeta = fixture.nativeElement.querySelector('.lista-celular .movimiento-celular') as HTMLElement;
    const cabecera = tarjeta.querySelector('header')!;
    expect(cabecera.textContent).toContain('Cliente de prueba');
    expect(cabecera.textContent).toContain('354.00');
    expect(tarjeta.querySelector('.estado-celular')?.textContent).toContain('Detracción pendiente');
    expect(tarjeta.querySelector('details')?.open).toBe(false);
    expect(tarjeta.querySelector('details')?.textContent).toContain('Pago a JD cubierto');
    const pago = Array.from(tarjeta.querySelectorAll('button')).find(b => b.textContent?.includes('Registrar pago a JD'))!;
    expect(pago.disabled).toBe(true);
    const abrir = vi.spyOn(pagina, 'abrirCobro').mockImplementation(() => {});
    Array.from(tarjeta.querySelectorAll('button')).find(b => b.textContent?.trim() === 'Detracción')!.click();
    expect(abrir).toHaveBeenCalledWith(soloConstancia, true);
  });

  it('filtra las tarjetas y conserva los montos en dólares y el depósito BN en soles', async () => {
    const {fixture, pagina} = await preparar([soloConstancia, {...soloConstancia,
      ventaId: 892, clienteNombre: 'Cliente en dólares', moneda: 'DOLARES',
      saldo: 118, netoPorCobrar: 103.84, deduccionPendiente: 14.16, montoDetraccionSoles: 52,
    }]);
    pagina.busqueda.set('Cliente en dólares');
    await fixture.whenStable();
    const tarjetas = fixture.nativeElement.querySelectorAll('.lista-celular .movimiento-celular');
    expect(tarjetas).toHaveLength(1);
    expect(tarjetas[0].querySelector('header').textContent).toContain('US$ 118.00');
    expect(tarjetas[0].querySelector('.desglose-celular').textContent).toContain('US$ 103.84');
    expect(tarjetas[0].textContent).toContain('Depósito BN del comprobante: S/ 52.00');
  });

  it('explica que la cuota a JD está cubierta y que falta la constancia de la venta', async () => {
    const {fixture} = await preparar();
    const tabla = fixture.nativeElement.querySelector('tbody') as HTMLElement;
    expect(tabla.textContent).toContain('Pago a JD cubierto');
    expect(tabla.textContent).toContain('La venta sigue pendiente por la constancia de detracción');
    expect(tabla.textContent).toContain('Constancia pendiente');
    const pago = Array.from(tabla.querySelectorAll('button')).find(b => b.textContent?.includes('Registrar pago a JD'))!;
    expect(pago.disabled).toBe(true);
    expect(Array.from(tabla.querySelectorAll('button')).find(b => b.textContent?.trim() === 'Detracción')?.disabled).toBe(false);
  });

  it('mantiene el pago pendiente y no declara cubierta una cuota con abono parcial', async () => {
    const {fixture} = await preparar([{...soloConstancia, netoPorCobrar: 100, saldo: 454,
      cuotas: [{...soloConstancia.cuotas![0], pendiente: 100, pagado: 2496, estado: 'PENDIENTE'}]}]);
    const tabla = fixture.nativeElement.querySelector('tbody') as HTMLElement;
    expect(tabla.textContent).toContain('Pago a JD pendiente');
    expect(tabla.textContent).not.toContain('Pago a JD cubierto');
    expect(tabla.textContent).not.toContain('La venta sigue pendiente por la constancia');
  });
});
