import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap } from '@angular/router';
import { AuthCallback } from './auth-callback';
import { AuthService } from './auth.service';

describe('Retorno de autenticación y recuperación', () => {
  async function preparar(parametros: Record<string, string>, pendiente = true) {
    const auth = {
      tieneLoginPendiente: vi.fn(() => pendiente),
      iniciarLogin: vi.fn().mockResolvedValue(undefined),
      completarLogin: vi.fn().mockResolvedValue(undefined),
      destinoPendiente: vi.fn(() => '/ventas'),
    };
    const router = { navigateByUrl: vi.fn().mockResolvedValue(true) };
    TestBed.configureTestingModule({
      imports: [AuthCallback],
      providers: [
        { provide: AuthService, useValue: auth },
        { provide: Router, useValue: router },
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(parametros) } } },
      ],
    });
    const fixture = TestBed.createComponent(AuthCallback);
    await fixture.whenStable();
    return { auth, router, componente: fixture.componentInstance };
  }

  it('descarta el código de un enlace sin state y solicita otro acceso', async () => {
    const { auth, componente } = await preparar({ code: 'codigo-no-solicitado' });
    expect(auth.completarLogin).not.toHaveBeenCalled();
    expect(auth.iniciarLogin).toHaveBeenCalledWith('/');
    expect(componente.error()).toBe('');
  });

  it('reinicia de forma segura cuando el correo se abre en una pestaña sin PKCE', async () => {
    const { auth } = await preparar({ code: 'codigo-de-otra-pestana', state: 'estado-original' }, false);
    expect(auth.completarLogin).not.toHaveBeenCalled();
    expect(auth.iniciarLogin).toHaveBeenCalledOnce();
  });

  it('el retorno iniciado en la misma pestaña pasa por la validación habitual', async () => {
    const { auth, router } = await preparar({ code: 'codigo', state: 'estado' });
    expect(auth.completarLogin).toHaveBeenCalledWith('codigo', 'estado');
    expect(auth.iniciarLogin).not.toHaveBeenCalled();
    expect(router.navigateByUrl).toHaveBeenCalledWith('/ventas', { replaceUrl: true });
  });

  it('muestra los errores de Keycloak sin entrar en un ciclo de redirecciones', async () => {
    const { auth, componente } = await preparar({ error: 'access_denied' });
    expect(auth.iniciarLogin).not.toHaveBeenCalled();
    expect(auth.completarLogin).not.toHaveBeenCalled();
    expect(componente.error()).toContain('access_denied');
  });
});
