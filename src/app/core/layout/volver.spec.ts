import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { routes } from '../../app.routes';
import { destinoVolver, tieneVolverPropio, VolverComponent } from './volver';

@Component({ template: '' })
class PaginaPrueba {}

describe('Navegación para volver', () => {
  it.each([
    ['/ventas/nueva', '/ventas'], ['/ventas/61?origen=cotizacion', '/ventas'],
    ['/proformas/nueva', '/proformas'], ['/catalogo/productos/3/editar', '/catalogo/productos'],
    ['/catalogo/categorias/nueva', '/catalogo/categorias'], ['/clientes/8/editar', '/clientes'],
    ['/proveedores/8/historial', '/proveedores'], ['/servicios/ordenes/41/editar', '/servicios/ordenes/41'],
    ['/servicios/ordenes/41', '/servicios/ordenes'], ['/servicios/agenda-mantenimientos', '/postventa'],
    ['/configuracion/accesos', '/configuracion'], ['/compras/por-pagar', '/compras'],
    ['/cobranza?clienteId=6', '/'],
  ])('desde %s regresa a %s', (url, esperado) => {
    expect(destinoVolver(url)?.ruta).toBe(esperado);
  });

  it('todos los destinos de las pantallas registradas son rutas internas existentes', () => {
    const paginas = routes.find(r => r.children)?.children ?? [];
    for (const pagina of paginas) {
      if (!pagina.path) continue;
      const url = '/' + pagina.path.replace(/:id/g, '123');
      const destino = destinoVolver(url);
      expect(destino, url).not.toBeNull();
      expect(paginas.some(r => r.path !== undefined && new RegExp('^/' + r.path.replace(/:id/g, '\\d+') + '$').test(destino!.ruta)), url).toBe(true);
    }
    expect(destinoVolver('/')).toBeNull();
    expect(destinoVolver('/auth/callback?code=prueba')).toBeNull();
  });

  it('actualiza el enlace al navegar, vuelve al listado y no duplica el retorno del detalle', async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([
      { path: '', component: PaginaPrueba }, { path: 'ventas', component: PaginaPrueba },
      { path: 'ventas/nueva', component: PaginaPrueba }, { path: 'ventas/:id', component: PaginaPrueba },
    ])] });
    const fixture = TestBed.createComponent(VolverComponent);
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/ventas/nueva'); await fixture.whenStable();
    const enlace = fixture.nativeElement.querySelector('a') as HTMLAnchorElement;
    expect(enlace.textContent).toContain('Volver a ventas');
    enlace.click(); await fixture.whenStable();
    expect(router.url).toBe('/ventas');
    expect(fixture.nativeElement.textContent).toContain('Volver al inicio');
    await router.navigateByUrl('/ventas/61'); await fixture.whenStable();
    expect(tieneVolverPropio('/ventas/61')).toBe(true);
    expect(fixture.nativeElement.querySelector('nav')).toBeNull();
  });
});
