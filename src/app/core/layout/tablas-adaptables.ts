import { AfterViewInit, Directive, ElementRef, NgZone, OnDestroy, inject } from '@angular/core';

interface GuiaTabla {
  tabla: HTMLTableElement;
  guia: HTMLDivElement;
  anterior: HTMLButtonElement;
  siguiente: HTMLButtonElement;
  texto: HTMLSpanElement;
  actualizar: () => void;
}

/** Etiquetas para las tarjetas móviles y ayuda cuando una tabla conserva sus columnas. */
@Directive({ selector: '[appTablasAdaptables]' })
export class TablasAdaptablesDirective implements AfterViewInit, OnDestroy {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  private readonly zona = inject(NgZone);
  private readonly guias = new Map<HTMLElement, GuiaTabla>();
  private cambios?: MutationObserver;
  private medidas?: ResizeObserver;
  private frame: number | null = null;

  private readonly programar = () => {
    if (this.frame !== null) return;
    this.frame = requestAnimationFrame(() => { this.frame = null; this.revisar(); });
  };

  ngAfterViewInit() {
    this.zona.runOutsideAngular(() => {
      this.cambios = new MutationObserver(this.programar);
      this.cambios.observe(this.host, { childList: true, subtree: true, characterData: true });
      this.medidas = new ResizeObserver(this.programar);
      window.addEventListener('resize', this.programar);
      this.programar();
    });
  }

  private revisar() {
    const contenedores = new Set(this.host.querySelectorAll<HTMLElement>('.table-responsive, .tabla-desplazable, .tabla-cobranza'));
    for (const [contenedor, guia] of this.guias) {
      if (!contenedores.has(contenedor) || contenedor.querySelector('table') !== guia.tabla) this.quitar(contenedor, guia);
    }
    for (const contenedor of contenedores) {
      const tabla = contenedor.querySelector('table');
      if (!tabla) continue;
      if (contenedor.classList.contains('tabla-vertical-movil')) {
        const titulos = [...tabla.querySelectorAll('thead th')].map(th => th.textContent?.replace(/\s+/g, ' ').trim() || 'Acciones');
        for (const fila of tabla.querySelectorAll('tbody tr')) {
          let columna = 0;
          for (const celda of fila.querySelectorAll<HTMLTableCellElement>(':scope > td')) {
            const etiqueta = titulos[columna] || 'Detalle';
            if (celda.colSpan === 1) {
              celda.dataset['label'] = etiqueta;
              celda.classList.toggle('dato-amplio', /producto|cliente|descripci|observaci|trabajo|acci[oó]n|detalle/i.test(etiqueta));
            }
            columna += celda.colSpan;
          }
        }
      }
      let entrada = this.guias.get(contenedor);
      if (!entrada) {
        const guia = document.createElement('div');
        guia.className = 'guia-tabla-movil';
        const anterior = this.boton('←', 'Ver columnas anteriores');
        const siguiente = this.boton('→', 'Ver más columnas');
        const texto = document.createElement('span');
        guia.append(anterior, texto, siguiente);
        contenedor.before(guia);
        const mover = (direccion: number) => contenedor.scrollBy({ left: direccion * contenedor.clientWidth * .8,
          behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' });
        anterior.addEventListener('click', () => mover(-1));
        siguiente.addEventListener('click', () => mover(1));
        const actualizar = () => {
          const ancho = contenedor.clientWidth;
          const desborda = ancho > 0 && contenedor.scrollWidth > ancho + 2;
          guia.hidden = !desborda;
          anterior.disabled = contenedor.scrollLeft <= 2;
          siguiente.disabled = contenedor.scrollLeft + ancho >= contenedor.scrollWidth - 2;
          const mensaje = anterior.disabled ? 'Desliza para ver más columnas' : siguiente.disabled ? 'Puedes volver a las columnas anteriores' : 'Hay columnas a ambos lados';
          if (texto.textContent !== mensaje) texto.textContent = mensaje;
          if (desborda && !contenedor.hasAttribute('tabindex')) {
            contenedor.tabIndex = 0;
            contenedor.setAttribute('aria-label', 'Tabla con desplazamiento horizontal');
          }
        };
        entrada = { tabla, guia, anterior, siguiente, texto, actualizar };
        this.guias.set(contenedor, entrada);
        contenedor.addEventListener('scroll', actualizar, { passive: true });
        this.medidas?.observe(contenedor);
        this.medidas?.observe(tabla);
      }
      entrada.actualizar();
    }
  }

  private boton(texto: string, etiqueta: string) {
    const boton = document.createElement('button');
    boton.type = 'button'; boton.textContent = texto; boton.setAttribute('aria-label', etiqueta);
    return boton;
  }

  private quitar(contenedor: HTMLElement, entrada: GuiaTabla) {
    contenedor.removeEventListener('scroll', entrada.actualizar);
    this.medidas?.unobserve(contenedor); this.medidas?.unobserve(entrada.tabla);
    entrada.guia.remove(); this.guias.delete(contenedor);
  }

  ngOnDestroy() {
    this.cambios?.disconnect(); this.medidas?.disconnect();
    window.removeEventListener('resize', this.programar);
    if (this.frame !== null) cancelAnimationFrame(this.frame);
    for (const [contenedor, guia] of this.guias) this.quitar(contenedor, guia);
  }
}
