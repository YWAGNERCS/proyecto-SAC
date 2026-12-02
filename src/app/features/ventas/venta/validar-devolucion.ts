/** Validación visible antes de enviar una devolución al backend. */
export function validarDevolucion(lineas: {detalleVentaId:number;descripcion:string;disponible:number}[], cantidades:Record<number,number>, motivo:string):string|null {
  let elegidas=0;
  for(const l of lineas) {
    const n=cantidades[l.detalleVentaId] ?? 0;
    if(!Number.isFinite(n) || !Number.isInteger(n) || n<0) return `${l.descripcion}: ingrese una cantidad entera, desde 0 hasta ${l.disponible}.`;
    if(n>l.disponible) return `${l.descripcion}: solo hay ${l.disponible} disponible(s) para devolver.`;
    if(n>0) elegidas++;
  }
  if(!elegidas) return 'Indique al menos una unidad para devolver.';
  if(motivo.trim().length<5 || motivo.trim().length>250) return 'Explique el motivo de la devolución (entre 5 y 250 caracteres).';
  return null;
}
