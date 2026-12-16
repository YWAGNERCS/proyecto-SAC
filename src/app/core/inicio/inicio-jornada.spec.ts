import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { Inicio } from './inicio';
import { AuthService } from '../auth/auth.service';
import { PreferenciasService } from '../services/preferencias-service';
import { FacturacionService } from '../services/facturacion-service';
import { VentaService } from '../../features/ventas/venta/venta-service';
import { CobranzaService } from '../../features/cobranza/cobro/cobranza-service';
import { OrdenService } from '../../features/servicios/orden/orden-service';
import { MantenimientoService } from '../../features/postventa/mantenimiento/mantenimiento-service';

describe('Inicio organizado para la jornada', () => {
  beforeEach(() => { vi.useFakeTimers({ toFake: ['Date'] }); vi.setSystemTime(new Date('2026-12-16T12:00:00')); });
  afterEach(() => vi.useRealTimers());

  async function preparar(opciones: { falloFacturacion?: boolean; falloVisitas?: boolean } = {}) {
    const ventas = [
      { id: 1, estado: 'REGISTRADA', moneda: 'SOLES', total: 120, importeVigente: 100, fechaVenta: '2026-12-01', comprobanteId: 1, clienteNombre: 'Cliente A' },
      { id: 2, estado: 'REGISTRADA', moneda: 'DOLARES', total: 50, fechaVenta: '2026-12-10', comprobanteId: null, tipoCambio: 4, clienteNombre: 'Cliente B' },
      { id: 3, estado: 'ANULADA', moneda: 'SOLES', total: 500, fechaVenta: '2026-12-10', comprobanteId: 3, clienteNombre: 'Cliente C' },
      { id: 4, estado: 'REGISTRADA', moneda: 'SOLES', total: 80, importeVigente: 0, devueltaTotalmente: true, fechaVenta: '2026-12-10', comprobanteId: 4, clienteNombre: 'Cliente D' },
    ];
    const cobros = [
      { id: 1, estado: 'VIGENTE', moneda: 'SOLES', metodoPago: 'TRANSFERENCIA', montoTotal: 40, fecha: '2026-12-12', clienteNombre: 'Cliente A' },
      { id: 2, estado: 'VIGENTE', moneda: 'DOLARES', metodoPago: 'DEPOSITO', montoTotal: 20, fecha: '2026-12-13', clienteNombre: 'Cliente B' },
      { id: 3, estado: 'VIGENTE', moneda: 'SOLES', metodoPago: 'DETRACCION', montoTotal: 10, fecha: '2026-12-12' },
      { id: 4, estado: 'VIGENTE', moneda: 'SOLES', metodoPago: 'RETENCION', montoTotal: 5, fecha: '2026-12-12' },
      { id: 5, estado: 'ANULADO', moneda: 'SOLES', metodoPago: 'EFECTIVO', montoTotal: 999, fecha: '2026-12-12' },
    ];
    const cuentas = [
      { ventaId: 1, moneda: 'SOLES', saldo: 160, netoPorCobrar: 160, deduccionPendiente: 0, diasAtraso: 0,
        cuotas: [{ vencimiento: '2026-12-15', pendiente: 80 }, { vencimiento: '2027-01-15', pendiente: 80 }] },
      { ventaId: 2, moneda: 'DOLARES', saldo: 5, netoPorCobrar: 0, deduccionPendiente: 5, diasAtraso: 3 },
    ];
    const ordenes = [{ id: 10, estado: 'PROGRAMADA', tipo: 'INSTALACION', fechaProgramada: '2026-12-16', horaInicio: '09:00', tecnico: 'Luis', clienteNombre: 'Cliente A' }];
    const visitas = [
      { id: 1, estado: 'PENDIENTE', fechaProgramada: '2026-12-16', ordenTrabajoId: 10, clienteNombre: 'Cliente A' },
      { id: 2, estado: 'PENDIENTE', fechaProgramada: '2026-12-16', ordenTrabajoId: null, clienteNombre: 'Cliente B' },
      { id: 3, estado: 'CANCELADO', fechaProgramada: '2026-12-16', ordenTrabajoId: null, clienteNombre: 'Cliente C' },
    ];
    TestBed.configureTestingModule({ providers: [provideRouter([]),
      { provide: AuthService, useValue: { autenticado: () => true, usuario: () => ({ nombre: 'Lucy' }) } },
      { provide: PreferenciasService, useValue: { periodoTablero: () => 'MES' } },
      { provide: VentaService, useValue: { listar: () => of(ventas) } },
      { provide: CobranzaService, useValue: { historial: () => of(cobros), porCobrar: () => of(cuentas) } },
      { provide: OrdenService, useValue: { listar: () => of(ordenes) } },
      { provide: MantenimientoService, useValue: { listarRango: () => opciones.falloVisitas ? throwError(() => new Error('Sin conexión')) : of(visitas) } },
      { provide: FacturacionService, useValue: { estados: () => opciones.falloFacturacion ? throwError(() => new Error('Sin conexión')) : of([{ ventaId: 1, comprobante: { estado: 'RECHAZADO' } }]) } },
    ] });
    const fixture = TestBed.createComponent(Inicio); await fixture.whenStable();
    return { fixture, pagina: fixture.componentInstance, raiz: fixture.nativeElement as HTMLElement };
  }

  it('presenta atención y servicios antes de importes y gráficos, con los tres accesos de creación', async () => {
    const { raiz } = await preparar();
    expect([...raiz.querySelectorAll('.tablero section h2')].map(e => e.textContent?.trim())).toEqual([
      'Lo que requiere atención', 'Servicios de hoy', 'Dinero por cobrar', 'Resumen del periodo', 'Últimos movimientos', 'Ventas por mes',
    ]);
    expect([...raiz.querySelectorAll('.accesos a')].map(a => a.getAttribute('href'))).toEqual(['/proformas/nueva', '/ventas/nueva', '/servicios/ordenes/nueva']);
  });

  it('separa monedas y descuenta devoluciones sin sumar constancias o cobros anulados como dinero recibido', async () => {
    const { pagina } = await preparar();
    expect(pagina.resumenPeriodo()).toEqual({ cantidad: 2, ventasSoles: 100, ventasDolares: 50, cobrosSoles: 40, cobrosDolares: 20 });
    expect(pagina.pagosVencidos()).toBe(1);
    expect(pagina.deduccionesPendientes()).toBe(1);
    expect(pagina.porEmitir()).toBe(1);
    expect(pagina.enviosPorRevisar()).toBe(1);
    expect(pagina.movimientosRecientes().some(m => m.clave === 'cobro-3' || m.clave === 'cobro-4' || m.clave === 'cobro-5')).toBe(false);
  });

  it('evita duplicar una visita con su orden y mantiene la jornada actual al consultar otro mes', async () => {
    const { pagina } = await preparar();
    expect(pagina.serviciosHoy().map(s => s.clave)).toEqual(['orden-10', 'visita-2']);
    pagina.elegirPreset('MES_ANTERIOR');
    expect(pagina.resumenPeriodo().cantidad).toBe(0);
    expect(pagina.serviciosHoy()).toHaveLength(2);
    expect(pagina.pagosVencidos()).toBe(1);
  });

  it('indica fuentes no disponibles sin presentar ausencia de visitas o cero errores de envío', async () => {
    const { pagina, raiz } = await preparar({ falloFacturacion: true, falloVisitas: true });
    expect(pagina.error()).toBe(false);
    expect(pagina.errorFacturacion()).toBe(true);
    expect(pagina.errorMantenimientos()).toBe(true);
    expect(raiz.querySelector('.facturacion .contador')?.textContent).toBe('—');
    expect(raiz.textContent).not.toContain('No hay servicios programados para hoy');
    expect(pagina.resumenPeriodo().ventasSoles).toBe(100);
  });
});
