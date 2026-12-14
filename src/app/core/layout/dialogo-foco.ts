import { AfterViewInit, Directive, ElementRef, HostListener, OnDestroy, inject, input, output } from '@angular/core';

/** Foco de teclado dentro del diálogo y regreso al control que lo abrió. */
@Directive({selector:'[appDialogoFoco]'})
export class DialogoFocoDirective implements AfterViewInit, OnDestroy {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  readonly bloqueado = input(false);
  readonly activo = input(true);
  readonly cerrar = output<void>();
  private anterior: HTMLElement | null = null;
  private overflow = '';
  private iniciado = false;
  ngAfterViewInit() {
    if (!this.activo()) return;
    this.iniciado = true;
    this.anterior = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    this.overflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    this.host.nativeElement.focus();
  }
  @HostListener('keydown', ['$event']) teclado(e: KeyboardEvent) {
    if (!this.activo()) return;
    if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); if (!this.bloqueado()) this.cerrar.emit(); }
    if (e.key !== 'Tab') return;
    const campos = Array.from(this.host.nativeElement.querySelectorAll<HTMLElement>('button:not([disabled]),a[href],input:not([disabled]):not([type="hidden"]),textarea:not([disabled]),select:not([disabled]),summary,[tabindex="0"]')).filter(el => {
      for (let actual: HTMLElement | null = el; actual && actual !== this.host.nativeElement; actual = actual.parentElement) {
        const estilo = getComputedStyle(actual);
        if (actual.hidden || actual.hasAttribute('inert') || actual.getAttribute('aria-hidden') === 'true' || estilo.display === 'none' || estilo.visibility === 'hidden') return false;
        if (actual instanceof HTMLDetailsElement && !actual.open && !actual.querySelector('summary')?.contains(el)) return false;
      }
      return true;
    });
    const primero = campos[0], ultimo = campos.at(-1);
    if (!primero) { e.preventDefault(); return; }
    if (e.shiftKey && (document.activeElement === primero || document.activeElement === this.host.nativeElement)) { e.preventDefault(); ultimo?.focus(); }
    else if (!e.shiftKey && (document.activeElement === ultimo || document.activeElement === this.host.nativeElement)) { e.preventDefault(); primero.focus(); }
  }
  ngOnDestroy() { if (!this.iniciado) return; document.body.style.overflow = this.overflow; if (this.anterior?.isConnected) this.anterior.focus(); }
}
