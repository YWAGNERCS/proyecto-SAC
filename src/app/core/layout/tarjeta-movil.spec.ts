import { TestBed } from '@angular/core/testing';
import { TarjetaMovilComponent } from './tarjeta-movil';
import { OrdenMovilComponent } from './orden-movil';

describe('Tarjetas y acciones en celular', () => {
  it('conserva el nombre completo y cierra las acciones con Escape o al tocar fuera', async () => {
    const fixture = TestBed.createComponent(TarjetaMovilComponent);
    const titulo = 'Cliente con un nombre largo que debe leerse completo en el celular';
    fixture.componentRef.setInput('titulo', titulo);
    fixture.componentRef.setInput('referencia', 'Venta #61');
    await fixture.whenStable();
    const tarjeta = fixture.nativeElement as HTMLElement;
    expect(tarjeta.querySelector('.titulo')?.textContent).toBe(titulo);
    const menu = tarjeta.querySelector<HTMLDetailsElement>('.otras-acciones')!;
    const boton = menu.querySelector('summary')!;
    expect(boton.getAttribute('aria-label')).toContain('Venta #61');
    menu.open = true;
    boton.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    expect(menu.open).toBe(false);
    menu.open = true;
    document.body.click();
    expect(menu.open).toBe(false);
    fixture.componentRef.setInput('tieneAcciones', false); await fixture.whenStable();
    expect(tarjeta.querySelector('.otras-acciones')).toBeNull();
  });

  it('permite cambiar y quitar el orden usando el mismo contrato que los encabezados', async () => {
    const fixture = TestBed.createComponent(OrdenMovilComponent);
    fixture.componentRef.setInput('opciones', [{ campo: 'fecha', texto: 'Fecha' }]);
    const cambiar = vi.fn(); fixture.componentInstance.cambiar.subscribe(cambiar);
    await fixture.whenStable();
    const select = fixture.nativeElement.querySelector('select') as HTMLSelectElement;
    select.value = 'fecha:desc'; select.dispatchEvent(new Event('change'));
    expect(cambiar).toHaveBeenLastCalledWith({ campo: 'fecha', dir: 'desc' });
    select.value = ''; select.dispatchEvent(new Event('change'));
    expect(cambiar).toHaveBeenLastCalledWith(null);
  });
});
