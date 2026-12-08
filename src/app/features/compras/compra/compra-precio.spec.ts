import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject } from 'rxjs';
import { CompraFormComponent } from './compra-form';
import { CompraService } from './compra-service';
import { ProductoService } from '../../catalogo/producto/producto-service';
import { ProveedorService } from '../../proveedores/proveedor/proveedor-service';
import { Producto } from '../../catalogo/producto/producto.model';

describe('Precio de referencia de compras', () => {
  const productos: Producto[] = [
    { id: 1, nombre: 'Tubería', descripcion: '', moneda: 'SOLES', costoBase: 20, ultimoCostoCompra: 30, fechaUltimaCompra: '2026-12-01' },
    { id: 2, nombre: 'Material nuevo', descripcion: '', moneda: 'SOLES', costoBase: 25 },
    { id: 3, nombre: 'Material USD', descripcion: '', moneda: 'DOLARES', costoBase: 100 },
    { id: 4, nombre: 'Sin costo disponible', descripcion: '', moneda: 'SOLES' },
  ];
  async function preparar(lista = of(productos)) {
    TestBed.configureTestingModule({ providers: [provideRouter([]),
      { provide: CompraService, useValue: {} },
      { provide: ProductoService, useValue: { listarTodos: () => lista } },
      { provide: ProveedorService, useValue: { listarTodos: () => of([]) } },
    ] });
    const fixture = TestBed.createComponent(CompraFormComponent);
    await fixture.whenStable();
    return { fixture, c: fixture.componentInstance };
  }
  it('seleccionar el producto sugiere la última compra con IGV y conserva la edición manual al agregar', async () => {
    const { fixture, c } = await preparar();
    const select = fixture.nativeElement.querySelector('#productoCompraSelect') as HTMLSelectElement;
    select.selectedIndex = 1; select.dispatchEvent(new Event('change', { bubbles: true }));
    await fixture.whenStable();
    expect(c.nuevoDetalle.controls.precioUnitarioCompra.value).toBe(35.4);
    expect(fixture.nativeElement.textContent).toContain('Última compra registrada');
    expect(fixture.nativeElement.textContent).toContain('por unidad, con IGV');
    c.nuevoDetalle.controls.precioUnitarioCompra.setValue(50);
    c.nuevoDetalle.controls.cantidad.setValue(6); c.agregarDetalle();
    expect(c.detalles.getRawValue()).toEqual([{ productoId: 1, cantidad: 6, precioUnitarioCompra: 50 }]);
    expect(c.total()).toBe(300);
    expect(c.precioReferencia()).toBeNull();
  });
  it('usa el costo base cuando no hay compras y no reutiliza el precio del producto anterior', async () => {
    const { c } = await preparar();
    c.nuevoDetalle.controls.productoId.setValue(1);
    c.nuevoDetalle.controls.productoId.setValue(2);
    expect(c.nuevoDetalle.controls.precioUnitarioCompra.value).toBe(29.5);
    expect(c.precioReferencia()?.origen).toBe('Costo base del catálogo');
    c.nuevoDetalle.controls.productoId.setValue(4);
    expect(c.nuevoDetalle.controls.precioUnitarioCompra.value).toBe(0);
    expect(c.precioReferencia()).toBeNull();
    c.agregarDetalle();expect(c.detalles.length).toBe(0);
  });
  it('muestra la moneda original y solo sugiere cuando coincide con la moneda de compra', async () => {
    const { fixture, c } = await preparar();
    c.nuevoDetalle.controls.productoId.setValue(3);await fixture.whenStable();
    expect(c.precioReferencia()?.conIgv).toBe(118);
    expect(c.nuevoDetalle.controls.precioUnitarioCompra.value).toBe(0);
    expect(fixture.nativeElement.textContent).toContain('La compra está en otra moneda');
    c.form.controls.moneda.setValue('DOLARES');
    expect(c.nuevoDetalle.controls.precioUnitarioCompra.value).toBe(118);
    c.form.controls.moneda.setValue('SOLES');
    expect(c.nuevoDetalle.controls.precioUnitarioCompra.value).toBe(0);
  });
  it('carga el precio cuando llega el catálogo sin sobrescribir un importe escrito a mano', async () => {
    const lista = new Subject<Producto[]>();
    const { c } = await preparar(lista);
    c.nuevoDetalle.controls.productoId.setValue(1);
    c.nuevoDetalle.controls.precioUnitarioCompra.setValue(40);
    c.nuevoDetalle.controls.precioUnitarioCompra.markAsDirty();
    lista.next(productos);
    expect(c.nuevoDetalle.controls.precioUnitarioCompra.value).toBe(40);
    expect(c.precioReferencia()?.conIgv).toBe(35.4);
  });
});
