import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { describe, it, expect, vi } from 'vitest';
import { AccesosComponent } from './accesos';
import { CuentaAcceso, SeguridadService } from '../services/seguridad-service';
import { AuthService } from '../auth/auth.service';

const cuenta = (): CuentaAcceso => ({
  id: 'u1', usuario: 'lisandro', nombre: 'Lisandro', correo: '', rol: 'Administrador', habilitada: true,
  autenticadores: [{ nombre: 'Mi celular', tipo: 'Aplicación de códigos', registradoEn: 1797019200000 }],
  recuperacionConfigurada: true,
  sesiones: [{ id: 's1', ip: '192.0.2.1', iniciadaEn: 1797019200000, ultimoAcceso: 1797019260000,
    aplicaciones: ['SGE-JD'], actual: false }],
});

function preparar(respuesta = of([cuenta()])) {
  const seguridad = { accesos: vi.fn().mockReturnValue(respuesta),
    cerrarSesion: vi.fn().mockReturnValue(of({ sesionActual: false, mensaje: 'Sesión cerrada; hasta 5 minutos.' })) };
  const auth = { cerrarSesion: vi.fn() };
  TestBed.configureTestingModule({ imports: [AccesosComponent], providers: [provideRouter([]),
    { provide: SeguridadService, useValue: seguridad }, { provide: AuthService, useValue: auth }] });
  const fixture = TestBed.createComponent(AccesosComponent);
  fixture.detectChanges();
  return { fixture, componente: fixture.componentInstance, seguridad, auth };
}

describe('Cuentas y accesos', () => {
  it('muestra nombres y sesiones sin afirmar que cuenta celulares físicos', () => {
    const { fixture } = preparar();
    const texto = fixture.nativeElement.textContent;
    expect(texto).toContain('Mi celular');
    expect(texto).toContain('192.0.2.1');
    expect(texto).toContain('no permite contar con certeza los celulares físicos');
    expect(texto).toContain('Códigos de recuperación: Configurados');
  });

  it('no muestra ceros como definitivos mientras consulta ni después de un fallo', () => {
    const respuesta = new Subject<CuentaAcceso[]>();
    const { fixture } = preparar(respuesta);
    expect(fixture.nativeElement.querySelector('.resumen')).toBeNull();
    respuesta.error({ error: { message: 'Servicio no disponible' } });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.resumen')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Servicio no disponible');
  });

  it('seleccionar y cancelar no cierra ninguna sesión', () => {
    const { componente, seguridad } = preparar();
    componente.elegir(cuenta(), cuenta().sesiones[0]);
    expect(seguridad.cerrarSesion).not.toHaveBeenCalled();
    componente.seleccion.set(null);
    componente.confirmar();
    expect(seguridad.cerrarSesion).not.toHaveBeenCalled();
  });

  it('requiere confirmación, evita doble envío y retira solo la sesión cerrada', () => {
    const { componente, seguridad } = preparar();
    const pendiente = new Subject<{ sesionActual: boolean; mensaje: string }>();
    seguridad.cerrarSesion.mockReturnValue(pendiente);
    componente.elegir(cuenta(), cuenta().sesiones[0]);
    componente.confirmar(); componente.confirmar();
    expect(seguridad.cerrarSesion).toHaveBeenCalledExactlyOnceWith('u1', 's1');
    expect(componente.sesiones()).toBe(1);
    pendiente.next({ sesionActual: false, mensaje: 'Sesión cerrada; hasta 5 minutos.' });
    expect(componente.sesiones()).toBe(0);
    expect(componente.autenticadores()).toBe(1);
  });

  it('si falla conserva la sesión y no anuncia que se cerró', () => {
    const { componente, seguridad } = preparar();
    seguridad.cerrarSesion.mockReturnValue(throwError(() => ({ error: { message: 'No se pudo cerrar' } })));
    componente.elegir(cuenta(), cuenta().sesiones[0]);
    componente.confirmar();
    expect(componente.sesiones()).toBe(1);
    expect(componente.aviso()).toBe('');
    expect(componente.error()).toBe('No se pudo cerrar');
  });

  it('al cerrar la sesión actual también sale del navegador actual', () => {
    const { componente, seguridad, auth } = preparar();
    seguridad.cerrarSesion.mockReturnValue(of({ sesionActual: true, mensaje: 'Sesión cerrada' }));
    componente.elegir(cuenta(), { ...cuenta().sesiones[0], actual: true });
    componente.confirmar();
    expect(auth.cerrarSesion).toHaveBeenCalledOnce();
  });
});
