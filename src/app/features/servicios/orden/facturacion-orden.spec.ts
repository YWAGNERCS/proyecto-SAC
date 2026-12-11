import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { of, Subject } from 'rxjs';
import { OrdenDetalleComponent } from './orden-detalle';
import { OrdenService } from './orden-service';
import { OrdenTrabajo } from './orden.model';
import { ProductoService } from '../../catalogo/producto/producto-service';
import { AuthService } from '../../../core/auth/auth.service';
import { proveedorTasasDetraccion } from '../../../core/services/tasas-detraccion.testing';

async function preparar(contrato=false){
 const respuesta=new Subject<OrdenTrabajo>();const facturar=vi.fn().mockReturnValue(respuesta);
 const orden={id:7,tipo:'MANTENIMIENTO',estado:'REALIZADA',condicionCobro:'FACTURABLE',clienteNombre:'Cliente de prueba',
  tarifaContrato:contrato?{contratoId:3,montoSinIgv:1560,moneda:'SOLES',totalConIgv:1840.8}:null} as OrdenTrabajo;
 const resumen={total:1840.8,comprobante:'Factura',moneda:'SOLES',porcentaje:4,detraccion:74,depositoSoles:74,pagoJD:1766.8,
  ambienteEmision:'BETA',productos:[{nombre:'Mantenimiento acordado',cantidad:1,precio:1560,descuento:0}]};
 const revisar=vi.fn().mockReturnValue(of(resumen));
 TestBed.configureTestingModule({providers:[provideRouter([]),proveedorTasasDetraccion,
  {provide:ActivatedRoute,useValue:{snapshot:{paramMap:convertToParamMap({id:'7'})}}},
  {provide:AuthService,useValue:{puede:()=>true}},
  {provide:OrdenService,useValue:{obtener:()=>of(orden),facturar,resumenFacturacion:revisar}},
  {provide:ProductoService,useValue:{listarTodos:()=>of([{id:2,nombre:'Servicio antiguo',tipoProducto:'SERVICIO',precioVenta:9999,moneda:'SOLES'}])}},
 ]});
 TestBed.overrideComponent(OrdenDetalleComponent,{set:{template:`
  @if(dialogo()==='FACTURAR'){
   <app-selector-detraccion [(trabajoContratado)]="trabajoContratado" [(clasificacion)]="detraccion" [hayServicios]="true" [hayEquipos]="false" />
  }
  @if(revisionEmision();as r){<app-revision-emision [datos]="r" [descuentaStock]="false" [ocupado]="guardando()" [error]="errorDialogo()"
    [incierto]="resultadoIncierto()" (cancelado)="cerrarRevisionFactura()" (confirmado)="confirmarEmisionFactura()" />}
 `}});
 const f=TestBed.createComponent(OrdenDetalleComponent);await f.whenStable();const p=f.componentInstance;
 p.abrirFacturar();p.items.at(0).controls.productoId.setValue(2);await f.whenStable();
 return {f,p,revisar,facturar,respuesta};
}

describe('Facturación revisada de órdenes y visitas',()=>{
 it('exige clasificar el trabajo antes de consultar o emitir',async()=>{
  const {p,revisar,facturar}=await preparar();p.confirmarFactura();expect(revisar).not.toHaveBeenCalled();expect(facturar).not.toHaveBeenCalled();
  expect(p.errorDialogo()).toContain('trabajo realizado');
 });
 it.each([false,true])('usa el cálculo del servidor y exige confirmar; contrato=%s',async contrato=>{
  const {f,p,revisar,facturar}=await preparar(contrato);
  p.selectorDetraccion()!.elegirTrabajo('MANTENIMIENTO_AIRE_ACONDICIONADO');await f.whenStable();
  p.confirmarFactura();await f.whenStable();
  expect(revisar).toHaveBeenCalledWith(7,expect.objectContaining({clasificacionDetraccion:'CONSTRUCCION',trabajoContratado:'MANTENIMIENTO_AIRE_ACONDICIONADO'}));
  expect(facturar).not.toHaveBeenCalled();expect(p.revisionEmision()?.porcentaje).toBe(4);
  expect(p.revisionEmision()?.productos[0].precio).toBe(1560);expect(p.revisionEmision()?.neto).toBe(1766.8);
  expect(f.nativeElement.textContent).toContain('ya quedaron registrados al cerrar la orden');
  p.cerrarRevisionFactura();expect(facturar).not.toHaveBeenCalled();
  p.confirmarFactura();await f.whenStable();p.confirmarEmisionFactura();p.confirmarEmisionFactura();
  expect(facturar).toHaveBeenCalledOnce();expect(facturar).toHaveBeenCalledWith(7,expect.objectContaining({ambienteConfirmado:'BETA',clasificacionDetraccion:'CONSTRUCCION'}));
 });
 it('una respuesta incierta bloquea un segundo intento de emisión',async()=>{
  const {f,p,facturar,respuesta}=await preparar(true);
  p.selectorDetraccion()!.elegirTrabajo('MANTENIMIENTO_AIRE_ACONDICIONADO');await f.whenStable();p.confirmarFactura();await f.whenStable();
  p.confirmarEmisionFactura();respuesta.error(new HttpErrorResponse({status:0}));p.confirmarEmisionFactura();
  expect(p.resultadoIncierto()).toBe(true);expect(facturar).toHaveBeenCalledOnce();expect(p.errorDialogo()).toContain('Revise la venta');
  p.cerrarRevisionFactura();expect(p.revisionEmision()).toBeNull();p.confirmarFactura();expect(facturar).toHaveBeenCalledOnce();
 });
});
