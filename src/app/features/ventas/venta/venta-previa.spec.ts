import { proveedorTasasDetraccion } from '../../../core/services/tasas-detraccion.testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject } from 'rxjs';
import { vi } from 'vitest';
import { VentaFormComponent } from './venta-form';
import { ResumenVentaPrevia, VentaService } from './venta-service';
import { ProductoService } from '../../catalogo/producto/producto-service';
import { Producto } from '../../catalogo/producto/producto.model';
import { ClienteService } from '../../clientes/cliente/cliente-service';
import { TipoCambioService } from '../../../core/services/tipo-cambio-service';
import { DescuentoService } from '../../../core/services/descuento-service';
import { AuthService } from '../../../core/auth/auth.service';

beforeEach(() => { TestBed.configureTestingModule({providers:[proveedorTasasDetraccion]}); });

describe('Resumen antes de registrar una venta', () => {
  it('consulta al servidor, muestra el depósito y descarta un resumen al cambiar la cantidad', async () => {
    const producto: Producto = {id:1,nombre:'Mantenimiento de prueba',descripcion:'',tipoProducto:'SERVICIO',precioVenta:2500,moneda:'SOLES'};
    const siguiente = new Subject<ResumenVentaPrevia>();
    const resumenDirecta = vi.fn().mockReturnValueOnce(of({total:2950,comprobante:'Factura',moneda:'SOLES',porcentaje:12,
      detraccion:354,depositoSoles:354,pagoJD:2596})).mockReturnValue(siguiente);
    TestBed.configureTestingModule({providers:[provideRouter([]),
      {provide:AuthService,useValue:{puede:()=>false}},
      {provide:VentaService,useValue:{resumenDirecta}},
      {provide:ProductoService,useValue:{listarTodos:()=>of([producto])}},
      {provide:ClienteService,useValue:{listarTodos:()=>of([{id:1,tipo:'EMPRESA',nombreORazonSocial:'Prueba'}])}},
      {provide:DescuentoService,useValue:{tope:()=>of(30)}},
      {provide:TipoCambioService,useValue:{hoy:()=>of({fecha:'2026-12-07',compra:3.4,venta:3.5})}},
    ]});
    const fixture=TestBed.createComponent(VentaFormComponent);await fixture.whenStable();
    const pagina=fixture.componentInstance;
    pagina.form.controls.clienteId.setValue(1);pagina.elegirProducto(0,producto);
    pagina.trabajoContratado.set('MANTENIMIENTO');pagina.detraccion.set('MANTENIMIENTO_REPARACION');
    await fixture.whenStable();
    await vi.waitFor(()=>expect(pagina.resumenVenta()?.pagoJD).toBe(2596));
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('Banco de la Nación');
    expect(fixture.nativeElement.textContent).toContain('354.00');
    const confirmar = vi.spyOn(window, 'confirm').mockReturnValue(false);
    const opciones = fixture.nativeElement.querySelectorAll('app-selector-detraccion button') as NodeListOf<HTMLButtonElement>;
    opciones[1].click();
    await fixture.whenStable();
    pagina.confirmarYGuardar();
    expect(confirmar).not.toHaveBeenCalled();
    expect(pagina.errorMessage()).toContain('Revise la opción de detracción');
    pagina.trabajoContratado.set('MANTENIMIENTO');pagina.detraccion.set('MANTENIMIENTO_REPARACION');
    await fixture.whenStable();
    pagina.detalles.at(0).controls.cantidad.setValue(2);
    expect(pagina.resumenVenta()).toBeNull();
    expect(pagina.consultandoResumen()).toBe(true);
    pagina.confirmarYGuardar();
    expect(confirmar).not.toHaveBeenCalled();
    expect(pagina.errorMessage()).toContain('Espere');
    confirmar.mockRestore();
    fixture.destroy();
  });
});
