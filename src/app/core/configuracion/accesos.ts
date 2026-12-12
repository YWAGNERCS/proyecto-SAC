import { Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { CuentaAcceso, SeguridadService, SesionAbierta } from '../services/seguridad-service';

@Component({
  selector: 'app-accesos',
  imports: [DatePipe, RouterLink],
  templateUrl: './accesos.html',
  styleUrl: './accesos.css',
})
export class AccesosComponent {
  private readonly seguridad = inject(SeguridadService);
  private readonly auth = inject(AuthService);
  readonly cuentas = signal<CuentaAcceso[] | null>(null);
  readonly cargando = signal(false);
  readonly cerrando = signal(false);
  readonly error = signal('');
  readonly aviso = signal('');
  readonly seleccion = signal<{ cuenta: CuentaAcceso; sesion: SesionAbierta } | null>(null);
  readonly sesiones = computed(() => this.cuentas()?.reduce((n, c) => n + c.sesiones.length, 0) ?? 0);
  readonly autenticadores = computed(() => this.cuentas()?.reduce((n, c) => n + c.autenticadores.length, 0) ?? 0);

  constructor() { this.cargar(); }

  cargar() {
    if (this.cerrando()) return;
    this.cargando.set(true);
    this.cuentas.set(null);
    this.error.set('');
    this.seleccion.set(null);
    this.seguridad.accesos().subscribe({
      next: cuentas => { this.cuentas.set(cuentas); this.cargando.set(false); },
      error: err => {
        this.cargando.set(false);
        this.error.set(err.error?.message ?? 'No se pudieron consultar los accesos. Intenta actualizar.');
      },
    });
  }

  elegir(cuenta: CuentaAcceso, sesion: SesionAbierta) {
    if (this.cerrando()) return;
    this.error.set('');
    this.aviso.set('');
    this.seleccion.set({ cuenta, sesion });
    setTimeout(() => {
      const region = document.getElementById('confirmar-cierre');
      region?.focus();
      region?.scrollIntoView?.({ behavior: 'smooth', block: 'center' });
    });
  }

  confirmar() {
    const elegido = this.seleccion();
    if (!elegido || this.cerrando()) return;
    this.cerrando.set(true);
    this.error.set('');
    this.seguridad.cerrarSesion(elegido.cuenta.id, elegido.sesion.id).subscribe({
      next: respuesta => {
        this.cerrando.set(false);
        this.cuentas.update(cuentas => cuentas?.map(c => c.id === elegido.cuenta.id
          ? { ...c, sesiones: c.sesiones.filter(s => s.id !== elegido.sesion.id) } : c) ?? null);
        this.seleccion.set(null);
        this.aviso.set(respuesta.mensaje);
        if (respuesta.sesionActual) this.auth.cerrarSesion();
      },
      error: err => {
        this.cerrando.set(false);
        this.error.set(err.error?.message ?? 'No se pudo cerrar la sesión. No se confirmó el cierre.');
      },
    });
  }
}
