import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of, Subject } from 'rxjs';
import { ProductoForm } from './producto-form';
import { ProductoService } from './producto-service';
import { CategoriaService } from '../categoria/categoria-service';
import { AreaProductoService } from './area-producto-service';

describe('Editar un producto importado', () => {
  async function preparar() {
    const actualizar = vi.fn().mockReturnValue(new Subject());
    TestBed.configureTestingModule({ providers: [provideRouter([]),
      { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: '5' }) } } },
      { provide: ProductoService, useValue: { actualizar, estadoCatalogoPublico: () => of({habilitado:false}), obtener: () => of({
        id: 5, nombre: 'Equipo importado', categoriaId: 1, areaId: 2, tipoProducto: 'EQUIPO',
        sector: 'VENTILACION_FORZADA', moneda: 'DOLARES', costoPendiente: true, margenPorcentaje: 0,
        precioVentaFijo: 123.45, precioVenta: 123.45, stockActual: 0, stockMinimo: 0, visibleEnCatalogo: true,
      }) } },
      { provide: CategoriaService, useValue: { listar: () => of([{ id: 1, nombre: 'Equipos' }]) } },
      { provide: AreaProductoService, useValue: { listar: () => of([{ id: 2, nombre: 'Climatización' }]) } },
    ] });
    const fixture = TestBed.createComponent(ProductoForm); await fixture.whenStable();
    return { fixture, componente: fixture.componentInstance, actualizar };
  }
  it('guardar una descripción conserva el precio y el costo pendiente', async () => {
    const { componente, actualizar } = await preparar();
    componente['form'].controls.descripcion.setValue('Nueva descripción'); componente.guardar();
    expect(actualizar).toHaveBeenCalledWith(5, expect.objectContaining({ costoBase: null, precioVentaFijo: 123.45, moneda: 'DOLARES' }));
  });
  it('exige costo al volver al cálculo con margen', async () => {
    const { fixture, componente, actualizar } = await preparar(); componente.calcularConMargen(); await fixture.whenStable(); componente.guardar();
    expect(actualizar).not.toHaveBeenCalled();
    componente['form'].controls.costoBase.setValue(90); componente['form'].controls.margenPorcentaje.setValue(25);
    componente.guardar();
    expect(actualizar).toHaveBeenCalledWith(5, expect.objectContaining({ costoBase: 90, margenPorcentaje: 25, precioVentaFijo: null }));
  });
});
