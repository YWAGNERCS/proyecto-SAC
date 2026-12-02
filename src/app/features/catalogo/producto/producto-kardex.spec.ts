import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { ProductoKardexComponent } from './producto-kardex';
const datos = { productoId:492, producto:'Material', categoria:null, sector:'MATERIAL_SERVICIO', controlaStock:true,
 stockActual:20, stockMinimo:2, saldoInicial:10, totalEntradas:5, totalSalidas:2, totalDevoluciones:1,
 totalAjusteEntradas:3,totalAjusteSalidas:9,
 movimientos:[{fecha:'2026-12-01',tipo:'AJUSTE_SALIDA',documento:'Ajuste',tercero:'Operador',cantidad:9,precioUnitario:null,moneda:null,saldo:8}] };
function configurar() {
 TestBed.configureTestingModule({imports:[ProductoKardexComponent],providers:[provideHttpClient(),provideHttpClientTesting(),provideRouter([]),
  {provide:ActivatedRoute,useValue:{snapshot:{paramMap:convertToParamMap({id:'492'})}}}]});
 const fixture=TestBed.createComponent(ProductoKardexComponent);
 fixture.detectChanges();
 return {fixture,http:TestBed.inject(HttpTestingController)};
}
describe('Kardex consultado',()=>{
 afterEach(()=>TestBed.inject(HttpTestingController).verify());
 it('publica ajustes y separa saldo del periodo de stock actual',async()=>{
  const {fixture,http}=configurar();
  expect(fixture.nativeElement.textContent).toContain('Cargando kardex');
  expect(fixture.nativeElement.querySelector('.kpi')).toBeNull();
  http.expectOne(r=>r.url.endsWith('/kardex/492')).flush(datos);await fixture.whenStable();
  const tarjetas=Array.from(fixture.nativeElement.querySelectorAll('.kpi')) as HTMLElement[];
  expect(tarjetas.some(t=>t.textContent?.includes('Ajustes de entrada')&&t.textContent.includes('+3'))).toBe(true);
  expect(tarjetas.some(t=>t.textContent?.includes('Saldo final del periodo')&&t.textContent.includes('8'))).toBe(true);
  expect(tarjetas.some(t=>t.textContent?.includes('Stock actual (hoy)')&&t.textContent.includes('20'))).toBe(true);
 });
 it('retira datos anteriores si una nueva consulta es denegada',async()=>{
  const {fixture,http}=configurar();http.expectOne(r=>r.url.endsWith('/kardex/492')).flush(datos);await fixture.whenStable();
  fixture.componentInstance.buscar();
  http.expectOne(r=>r.url.endsWith('/kardex/492')).flush({}, {status:403,statusText:'Forbidden'});await fixture.whenStable();
  expect(fixture.nativeElement.querySelector('.kpi')).toBeNull();
  expect(fixture.nativeElement.textContent).toContain('Solicite acceso al administrador');
 });
 it('rechaza fechas invertidas sin conservar un resultado anterior',async()=>{
  const {fixture,http}=configurar();http.expectOne(r=>r.url.endsWith('/kardex/492')).flush(datos);await fixture.whenStable();
  for(const [id,valor] of [['kDesde','2026-12-10'],['kHasta','2026-12-01']]) {
   const input=fixture.nativeElement.querySelector('#'+id) as HTMLInputElement;input.value=valor;input.dispatchEvent(new Event('input'));
  }
  await fixture.whenStable();fixture.componentInstance.buscar();await fixture.whenStable();
  http.expectNone(r=>r.url.endsWith('/kardex/492'));
  expect(fixture.nativeElement.querySelector('.kpi')).toBeNull();
  expect(fixture.nativeElement.textContent).toContain('no puede ser posterior');
 });
});
