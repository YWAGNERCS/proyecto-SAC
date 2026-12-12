export type FiltroDatos = 'TODOS' | 'SIN_MARCA' | 'PRUEBA';
/** Marca explícita: no afirma que un registro sin marca sea un dato real verificado. */
export function esDatoPrueba(nombre: string | null | undefined): boolean {
  return /^(\[prueba\]|\[ejemplo\]|empresa ejemplo(?:\s|$)|cliente de ejemplo(?:\s|$))/iu.test(nombre?.trim() ?? '');
}
export function incluyeDatos(nombre: string | null | undefined, filtro: FiltroDatos): boolean {
  return filtro === 'TODOS' || esDatoPrueba(nombre) === (filtro === 'PRUEBA');
}
