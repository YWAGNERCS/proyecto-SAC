import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { VentaFormComponent } from './venta-form';
import { VentaService } from './venta-service';
import { ProductoService } from '../../catalogo/producto/producto-service';
import { Producto } from '../../catalogo/producto/producto.model';
import { ClienteService } from '../../clientes/cliente/cliente-service';
import { TipoCambioService } from '../../../core/services/tipo-cambio-service';
import { DescuentoService } from '../../../core/services/descuento-service';
import { AuthService } from '../../../core/auth/auth.service';

describe('Venta directa de una asistente sin acceso a costos', () => {
  it('muestra precio, subtotal, IGV y total al elegir un producto y cambiar su cantidad', async () => {
    const producto: Producto = {
      id: 1, nombre: 'Material de prueba', descripcion: '', tipoProducto: 'MATERIAL',
      precioVenta: 125, moneda: 'SOLES', stockActual: 100,
    };
    TestBed.configureTestingModule({
      imports: [VentaFormComponent],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { puede: () => false } },
        { provide: VentaService, useValue: {} },
        { provide: ProductoService, useValue: { listarTodos: () => of([producto]) } },
        { provide: ClienteService, useValue: { listarTodos: () => of([]) } },
        { provide: DescuentoService, useValue: { tope: () => of(10) } },
        { provide: TipoCambioService, useValue: { hoy: () => of({ fecha: '2026-12-03', compra: 3.4, venta: 3.5 }) } },
      ],
    });
    const fixture = TestBed.createComponent(VentaFormComponent);
    await fixture.whenStable();
    fixture.componentInstance.elegirProducto(0, producto);
    fixture.componentInstance.detalles.at(0).controls.cantidad.setValue(10);
    await fixture.whenStable();
    expect(fixture.componentInstance.preciosPorLinea()).toEqual([125]);
    expect(fixture.componentInstance.subtotal()).toBe(1250);
    expect(fixture.componentInstance.igv()).toBe(225);
    expect(fixture.componentInstance.total()).toBe(1475);
    const texto = fixture.nativeElement.textContent;
    expect(texto).toContain('125.00');
    expect(texto).toContain('1,250.00');
    expect(texto).toContain('225.00');
    expect(texto).toContain('1,475.00');
  });
});
