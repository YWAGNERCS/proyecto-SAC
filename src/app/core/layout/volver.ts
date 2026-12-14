import { Component, computed, inject } from '@angular/core';
import { NavigationEnd, Router, RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { filter, map } from 'rxjs';

export interface DestinoVolver { ruta: string; texto: string }

/** Destinos internos y previsibles, también al abrir una página desde un enlace. */
export function destinoVolver(url: string): DestinoVolver | null {
  const ruta = url.split(/[?#]/)[0].replace(/\/$/, '') || '/';
  if (ruta === '/' || ruta === '/login' || ruta.startsWith('/auth/')) return null;
  const destinos: [RegExp, string, string][] = [
    [/^\/servicios\/ordenes\/(\d+)\/editar$/, '/servicios/ordenes/$1', 'Volver a la orden'],
    [/^\/servicios\/ordenes\/.+$/, '/servicios/ordenes', 'Volver a órdenes'],
    [/^\/ventas\/.+$/, '/ventas', 'Volver a ventas'],
    [/^\/proformas\/.+$/, '/proformas', 'Volver a cotizaciones'],
    [/^\/compras\/por-pagar$/, '/compras', 'Volver a compras'],
    [/^\/compras\/.+$/, '/compras', 'Volver a compras'],
    [/^\/catalogo\/productos\/.+$/, '/catalogo/productos', 'Volver a productos'],
    [/^\/catalogo\/categorias\/.+$/, '/catalogo/categorias', 'Volver a categorías'],
    [/^\/catalogo\/categorias$/, '/catalogo/productos', 'Volver a productos'],
    [/^\/clientes\/.+$/, '/clientes', 'Volver a clientes'],
    [/^\/proveedores\/.+$/, '/proveedores', 'Volver a proveedores'],
    [/^\/configuracion\/.+$/, '/configuracion', 'Volver a configuración'],
    [/^\/servicios\/agenda-mantenimientos$/, '/postventa', 'Volver a mantenimientos'],
  ];
  for (const [patron, destino, texto] of destinos) {
    if (patron.test(ruta)) return { ruta: ruta.replace(patron, destino), texto };
  }
  return { ruta: '/', texto: 'Volver al inicio' };
}

/** Estas páginas ya tienen un enlace al comienzo; no se duplica el control. */
export function tieneVolverPropio(url: string): boolean {
  const ruta = url.split(/[?#]/)[0].replace(/\/$/, '');
  return /^\/ventas\/\d+$/.test(ruta)
    || /^\/catalogo\/productos\/\d+\/kardex$/.test(ruta)
    || /^\/(clientes|proveedores)\/\d+\/historial$/.test(ruta)
    || /^\/configuracion\/(permisos|historial|accesos)$/.test(ruta);
}

@Component({
  selector: 'app-volver',
  imports: [RouterLink],
  template: `@if (destino(); as d) {
    <nav aria-label="Volver a la sección anterior" class="navegacion-volver">
      <a class="btn btn-retroceder" [routerLink]="d.ruta">
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M19 12H5m7-7-7 7 7 7" /></svg>{{ d.texto }}
      </a>
    </nav>
  }`,
  styles: `.navegacion-volver{margin-bottom:16px}.btn-retroceder{min-height:44px;height:auto;white-space:normal;text-align:left}`,
})
export class VolverComponent {
  private readonly router = inject(Router);
  private readonly url = toSignal(this.router.events.pipe(
    filter(e => e instanceof NavigationEnd), map(e => e.urlAfterRedirects),
  ), { initialValue: this.router.url });
  readonly destino = computed(() => tieneVolverPropio(this.url()) ? null : destinoVolver(this.url()));
}
