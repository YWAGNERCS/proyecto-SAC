import { fechaLima } from './fecha-local';
describe('Fecha de Lima para exportar', () => {
  it('conserva el día local después de las 19:00 y alrededor de medianoche', () => {
    expect(fechaLima(new Date('2026-12-02T20:00:00-05:00'))).toBe('2026-12-02');
    expect(fechaLima(new Date('2026-12-02T23:59:59-05:00'))).toBe('2026-12-02');
    expect(fechaLima(new Date('2026-12-03T00:00:00-05:00'))).toBe('2026-12-03');
  });
});
