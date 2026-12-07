import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { ProformaFormComponent } from './proforma-form';
import { ProformaService } from './proforma-service';
import { ClienteService } from '../../clientes/cliente/cliente-service';
import { ProductoService } from '../../catalogo/producto/producto-service';
import { TipoCambioService } from '../../../core/services/tipo-cambio-service';
import { DescuentoService } from '../../../core/services/descuento-service';
import { AuthService } from '../../../core/auth/auth.service';

describe('Datos particulares de la cotización', () => {
  async function preparar() {
    const crear = vi.fn().mockReturnValue(of({ id: 1 }));
    TestBed.configureTestingModule({ providers: [provideRouter([]),
      { provide: ProformaService, useValue: { crear } },
      { provide: ClienteService, useValue: { listarTodos: () => of([]) } },
      { provide: ProductoService, useValue: { listarTodos: () => of([{ id: 1, nombre: 'Equipo', descripcion: 'Split pared', moneda: 'SOLES', precioVenta: 100 }]) } },
      { provide: TipoCambioService, useValue: { hoy: () => of({ venta: 3.5, fecha: '2026-12-04' }) } },
      { provide: DescuentoService, useValue: { tope: () => of(10) } },
      { provide: AuthService, useValue: { puede: () => true } },
    ] });
    const fixture = TestBed.createComponent(ProformaFormComponent);await fixture.whenStable();
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    vi.spyOn(window, 'scrollTo').mockImplementation(() => undefined);
    return { pagina: fixture.componentInstance, crear, fixture };
  }
  it('mantiene separado el mismo producto en dos ambientes y conserva las descripciones', async () => {
    const { pagina, crear } = await preparar();
    pagina.form.controls.clienteId.setValue(1);
    pagina.nuevoItem.patchValue({ productoId: 1, ambiente: 'Oficina 1', unidadMedida: 'Unid.' });pagina.agregarItem();
    pagina.items.at(0).controls.descripcionAmpliada.setValue('Incluye instalación');
    pagina.nuevoItem.patchValue({ productoId: 1, ambiente: 'Oficina 2' });pagina.agregarItem();
    expect(pagina.items.length).toBe(2);
    pagina.form.controls.cotizacion.patchValue({ atencion: ' Compras ', firmante: 'Responsable', cargo: 'Comercial', exclusiones: 'No incluye piezas' });
    pagina.guardar();
    expect(crear).toHaveBeenCalledWith(expect.objectContaining({
      cotizacion: expect.objectContaining({ atencion: 'Compras', firmante: 'Responsable', cargo: 'Comercial' }),
      items: [expect.objectContaining({ ambiente: 'Oficina 1', descripcionAmpliada: 'Incluye instalación' }),
        expect.objectContaining({ ambiente: 'Oficina 2', descripcionAmpliada: 'Split pared' })],
    }));
  });
  it('no guarda una firma sin responsable y permite continuar sin imagen', async () => {
    const { pagina, crear } = await preparar();
    pagina.form.controls.clienteId.setValue(1);pagina.nuevoItem.patchValue({ productoId: 1 });pagina.agregarItem();
    pagina.form.controls.cotizacion.controls.firmaImagen.setValue('data:image/png;base64,prueba');
    pagina.guardar();expect(crear).not.toHaveBeenCalled();expect(pagina.errorMessage()).toContain('responsable');
    pagina.form.controls.cotizacion.controls.firmaImagen.setValue('');pagina.guardar();expect(crear).toHaveBeenCalledOnce();
  });
});
