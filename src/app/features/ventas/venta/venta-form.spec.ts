import { proveedorTasasDetraccion } from '../../../core/services/tasas-detraccion.testing';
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

beforeEach(() => { TestBed.configureTestingModule({providers:[proveedorTasasDetraccion]}); });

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
    const c = fixture.componentInstance;
    c.productos.set([producto, ...Array.from({ length: 11 }, (_, i) => ({ ...producto, id: i + 2, nombre: 'Producto ' + (i + 2) }))]);
    expect(c.sugerencias(0)).toEqual([]);
    c.seleccionarCategoria(c.categoriasProductos()[0].clave);
    await fixture.whenStable();
    const buscador = fixture.nativeElement.querySelector('input[aria-label="Producto de la línea 1"]') as HTMLInputElement;
    buscador.dispatchEvent(new Event('focus')); await fixture.whenStable();
    expect(fixture.nativeElement.querySelectorAll('.sugerencias [role="option"]').length).toBe(12);
    buscador.value = 'Producto 12'; buscador.dispatchEvent(new Event('input', { bubbles: true }));
    await fixture.whenStable();
    expect(c.sugerencias(0).map(p => p.id)).toEqual([12]);
    buscador.value = ''; buscador.dispatchEvent(new Event('input', { bubbles: true }));
    await fixture.whenStable();
    fixture.nativeElement.querySelector('.sugerencias [role="option"]').dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
    await fixture.whenStable();
    expect(c.detalles.at(0).controls.productoId.value).toBe(producto.id);
    expect(c.lineaAbierta()).toBe(-1);
    buscador.dispatchEvent(new Event('focus')); await fixture.whenStable();
    expect(c.sugerencias(0).length).toBe(12);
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
    const servicio:Producto={id:20,nombre:'Instalación',descripcion:'',tipoProducto:'SERVICIO',precioVenta:300,moneda:'SOLES',categoriaId:3,categoriaNombre:'Servicios'};
    c.productos.set([...c.productos(),servicio]);
    c.agregarLinea();
    c.detalles.at(1).controls.busqueda.setValue('Producto');
    await fixture.whenStable();
    const categorias=fixture.nativeElement.querySelectorAll('.categoria-producto') as NodeListOf<HTMLButtonElement>;
    expect(categorias.length).toBe(2);
    categorias[1].click();await fixture.whenStable();
    expect(c.sugerencias(1).map(p=>p.id)).toEqual([20]);
    expect(c.detalles.at(1).controls.busqueda.value).toBe('');
    expect(c.detalles.at(0).controls.productoId.value).toBe(1);
    expect(c.detalles.at(0).controls.cantidad.value).toBe(10);
    expect(c.total()).toBe(1475);
    c.elegirProducto(1,servicio);await fixture.whenStable();
    expect(c.productosPorLinea().map(p=>p?.id)).toEqual([1,20]);
    expect(c.total()).toBe(1829);
  });
});
