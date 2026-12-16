import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { Inicio } from './inicio';
import { AuthService } from '../auth/auth.service';
import { PreferenciasService } from '../services/preferencias-service';
import { VentaService } from '../../features/ventas/venta/venta-service';
import { CobranzaService } from '../../features/cobranza/cobro/cobranza-service';
import { OrdenService } from '../../features/servicios/orden/orden-service';
import { MantenimientoService } from '../../features/postventa/mantenimiento/mantenimiento-service';
import { FacturacionService } from '../services/facturacion-service';

describe('Pendientes de cobranza en Inicio', () => {
  it('separa pagos y constancias por moneda y excluye las constancias de últimos pagos recibidos', async () => {
    TestBed.configureTestingModule({providers:[provideRouter([]),
      {provide:AuthService,useValue:{autenticado:()=>false}},
      {provide:PreferenciasService,useValue:{periodoTablero:()=> 'MES'}},
      {provide:VentaService,useValue:{listar:()=>of([])}},
      {provide:OrdenService,useValue:{listar:()=>of([])}},
      {provide:MantenimientoService,useValue:{listarRango:()=>of([])}},
      {provide:FacturacionService,useValue:{estados:()=>of([])}},
      {provide:CobranzaService,useValue:{porCobrar:()=>of([
        {ventaId:1,moneda:'SOLES',saldo:354,netoPorCobrar:0,deduccionPendiente:354,diasAtraso:0},
        {ventaId:2,moneda:'DOLARES',saldo:118,netoPorCobrar:103.84,deduccionPendiente:14.16,diasAtraso:5},
      ]),historial:()=>of([{id:1,metodoPago:'TRANSFERENCIA'},{id:2,metodoPago:'DETRACCION'},
        {id:3,metodoPago:'RETENCION'}])}},
    ]});
    const fixture=TestBed.createComponent(Inicio);fixture.componentInstance.cargar();await fixture.whenStable();
    const pagina=fixture.componentInstance;
    expect(pagina.porCobrar()).toMatchObject({pagoSoles:0,constanciasSoles:354,pagoDolares:103.84,
      constanciasDolares:14.16,vencidoSoles:0,vencidoDolares:118});
    expect(pagina.ultimosCobros().map(c=>c.id)).toEqual([1]);
  });
});
