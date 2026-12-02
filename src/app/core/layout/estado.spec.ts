import { TestBed } from '@angular/core/testing';
import { EstadoEtiquetaComponent } from './estado-etiqueta';
import { presentarEstado,fechaVencida } from './estado';

describe('Estados coherentes entre pantallas',()=>{
 it('una visita pasada se muestra vencida solo mientras está pendiente',()=>{
  expect(presentarEstado('mantenimiento','PENDIENTE',-1).clase).toBe('badge-danger');
  expect(presentarEstado('mantenimiento','PENDIENTE',15).clase).toBe('badge-info');
  expect(presentarEstado('mantenimiento','REALIZADO',-15).clase).toBe('badge-success');
 });
 it('las cancelaciones no se confunden con errores ni con deuda vencida',()=>{
  expect(presentarEstado('orden','CANCELADA').clase).toBe('badge-neutral');
  expect(presentarEstado('mantenimiento','CANCELADO',-5).clase).toBe('badge-neutral');
  expect(presentarEstado('movimiento','ANULADO').clase).toBe('badge-neutral');
  expect(presentarEstado('pago','ATRASADO').clase).toBe('badge-danger');
 });
 it('distingue la decisión del cliente de un fallo y evita atribuir una lectura del correo',()=>{
  expect(presentarEstado('proforma','RECHAZADA').texto).toBe('Rechazada por el cliente');
  expect(presentarEstado('proforma','RECHAZADA').clase).toBe('badge-neutral');
  expect(presentarEstado('proforma','PENDIENTE').texto).toBe('Pendiente de respuesta');
 });
 it('nunca muestra un estado desconocido como completado',()=>{
  expect(presentarEstado('pago','POR_CONFIRMAR').clase).toBe('badge-neutral');
  expect(presentarEstado('pago',null).texto).toBe('Sin estado');
 });
 it('compara el vencimiento por fecha local sin marcar hoy como atrasado',()=>{
  const hoy=new Date(2026,10,30,0,5);
  expect(fechaVencida('2026-11-29',hoy)).toBe(true);
  expect(fechaVencida('2026-11-30',hoy)).toBe(false);
  expect(fechaVencida('2026-12-01',hoy)).toBe(false);
  expect(fechaVencida(null,hoy)).toBe(false);
 });
 it('mantiene texto e icono visibles al cambiar el estado',async()=>{
  const f=TestBed.createComponent(EstadoEtiquetaComponent);
  f.componentRef.setInput('grupo','mantenimiento');f.componentRef.setInput('valor','PENDIENTE');f.componentRef.setInput('dias',-1);await f.whenStable();
  expect(f.nativeElement.textContent).toContain('Visita vencida');
  expect(f.nativeElement.querySelector('app-icono')).not.toBeNull();
  expect(f.nativeElement.querySelector('.badge-danger')).not.toBeNull();
  f.componentRef.setInput('valor','REALIZADO');await f.whenStable();
  expect(f.nativeElement.textContent).toContain('Realizada');
  expect(f.nativeElement.querySelector('.badge-danger')).toBeNull();
 });
});
