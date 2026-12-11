import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { proveedorTasasDetraccion } from '../../../core/services/tasas-detraccion.testing';
import { VentaFormComponent } from './venta-form';
import { VentaService } from './venta-service';
import { ProductoService } from '../../catalogo/producto/producto-service';
import { ClienteService } from '../../clientes/cliente/cliente-service';
import { TipoCambioService } from '../../../core/services/tipo-cambio-service';
import { DescuentoService } from '../../../core/services/descuento-service';
import { AuthService } from '../../../core/auth/auth.service';

async function preparar(){
  const respuesta=new Subject<never>();const registrar=vi.fn().mockReturnValue(respuesta);
  const producto={id:1,nombre:'Servicio',descripcion:'',tipoProducto:'SERVICIO' as const,moneda:'SOLES' as const,precioVenta:1000};
  TestBed.configureTestingModule({providers:[provideRouter([]),proveedorTasasDetraccion,
    {provide:AuthService,useValue:{puede:()=>false}},
    {provide:VentaService,useValue:{registrarVentaDirecta:registrar,resumenDirecta:()=>of({total:1180,comprobante:'Factura',moneda:'SOLES',ambienteEmision:'BETA',pagoJD:1180})}},
    {provide:ProductoService,useValue:{listarTodos:()=>of([producto])}},
    {provide:ClienteService,useValue:{listarTodos:()=>of([{id:1,tipo:'EMPRESA',ruc:'20998000140',nombreORazonSocial:'Cliente'}])}},
    {provide:DescuentoService,useValue:{tope:()=>of(30)}},
    {provide:TipoCambioService,useValue:{hoy:()=>of({fecha:'2026-12-09',compra:3.4,venta:3.5})}},
  ]});
  const f=TestBed.createComponent(VentaFormComponent);await f.whenStable();
  f.componentInstance.trabajoContratado.set('MANTENIMIENTO');f.componentInstance.detraccion.set('MANTENIMIENTO_REPARACION');
  f.componentInstance.form.controls.clienteId.setValue(1);f.componentInstance.elegirProducto(0,producto);
  await vi.waitFor(()=>expect(f.componentInstance.resumenVenta()).not.toBeNull());await f.whenStable();
  return {f,pagina:f.componentInstance,registrar,respuesta};
}
describe('Confirmación explícita antes de registrar venta',()=>{
  it('revisar y volver no registra; confirmar registra una sola vez',async()=>{
    const {f,pagina,registrar}=await preparar();
    pagina.confirmarYGuardar();await f.whenStable();expect(registrar).not.toHaveBeenCalled();
    expect(pagina.revisionEmision()?.total).toBe(1180);
    pagina.cerrarRevision();expect(registrar).not.toHaveBeenCalled();
    pagina.confirmarYGuardar();await f.whenStable();pagina.confirmarEmision();pagina.confirmarEmision();
    expect(registrar).toHaveBeenCalledOnce();
    expect(registrar).toHaveBeenCalledWith(expect.objectContaining({ambienteConfirmado:'BETA',clienteId:1}));
    f.destroy();
  });
  it('bloquea reenvío del registro cuando se desconoce el resultado',async()=>{
    const {f,pagina,registrar,respuesta}=await preparar();
    pagina.confirmarYGuardar();await f.whenStable();pagina.confirmarEmision();
    respuesta.error(new HttpErrorResponse({status:0}));
    pagina.confirmarEmision();expect(registrar).toHaveBeenCalledOnce();
    expect(pagina.resultadoIncierto()).toBe(true);
    expect(pagina.errorMessage()).toContain('Revise las ventas registradas');f.destroy();
  });
});
