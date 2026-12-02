import { HttpErrorResponse } from '@angular/common/http';
import { mensajeErrorConsulta } from './error-consulta';
describe('Errores de consulta', () => {
  it('distingue sesión, permiso, disponibilidad y error interno sin filtrar SQL', () => {
    expect(mensajeErrorConsulta(new HttpErrorResponse({ status: 401 }), 'el Kardex')).toContain('Inicie sesión');
    expect(mensajeErrorConsulta(new HttpErrorResponse({ status: 403 }), 'el Kardex')).toContain('Solicite acceso');
    expect(mensajeErrorConsulta(new HttpErrorResponse({ status: 503 }), 'el Kardex')).toContain('temporalmente');
    const mensaje = mensajeErrorConsulta(new HttpErrorResponse({ status: 500, error: { message: 'SQL secreto' } }), 'el Kardex');
    expect(mensaje).toContain('soporte'); expect(mensaje).not.toContain('SQL');
  });
});
