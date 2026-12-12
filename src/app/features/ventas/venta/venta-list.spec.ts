import { ResumenEconomicoService } from './resumen-economico-service';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, Subject, of, throwError } from 'rxjs';
import { VentaListComponent } from './venta-list';
import { VentaService } from './venta-service';
import { VentaResponse } from './venta.model';
import { AuthService } from '../../../core/auth/auth.service';
import { FacturacionService } from '../../../core/services/facturacion-service';
import { DescargaService } from '../../../core/services/descarga-service';
import { CobranzaService } from '../../cobranza/cobro/cobranza-service';
import { MantenimientoService } from '../../postventa/mantenimiento/mantenimiento-service';

const base = {clienteNombre:'Cliente de prueba',clienteId:1,fechaVenta:'2026-11-28',tipoPago:'CREDITO',estado:'REGISTRADA',estadoPago:'PENDIENTE',moneda:'SOLES',tipoDeduccion:'NINGUNA',total:118,subtotal:100,igv:18,comprobanteId:1,detalles:[{productoNombre:'Servicio de prueba',cantidad:1,precioUnitario:100,descuentoPorcentaje:0,subtotalDetalle:100}]} as VentaResponse;
const visita = {id:11,origen:'VENTA',ventaId:1,equipos:'Aire acondicionado',fechaProgramada:'2031-02-28',diasParaFecha:1000,estado:'PENDIENTE',fechaRealizada:null,tecnico:'Técnico de prueba',ordenTrabajoId:99};

function configurar(id?: string, opciones: { obtener?: ReturnType<typeof vi.fn>; deVenta?: ReturnType<typeof vi.fn>; reportePagina?: ReturnType<typeof vi.fn> } = {}) {
 const parametros = new BehaviorSubject(convertToParamMap(id ? {id} : {}));
 const obtener = opciones.obtener ?? vi.fn((numero:number)=>of({...base,id:numero}));
 const deVenta = opciones.deVenta ?? vi.fn(()=>of([visita]));
 const reportePagina=opciones.reportePagina ?? vi.fn(()=>of({ventas:{contenido:[{...base,id:1},{...base,id:2}],total:2,totalPaginas:1},resumen:[],anuladas:0}));
 const descargar=vi.fn((_ruta:string,_nombre:string,_filtros?:Record<string,string>)=>of(undefined));
 const opcionesNota=vi.fn(()=>of({comprobanteId:15,numero:'F001-15',moneda:'SOLES',lineas:[
  {detalleVentaId:1,descripcion:'Equipo de prueba',vendida:1,disponible:1,precioBase:1800,permiteStock:true},
  {detalleVentaId:2,descripcion:'Material ya devuelto',vendida:1,disponible:0,precioBase:13,permiteStock:true}
 ]}));
 const emitirNota=vi.fn((_id: number, _request: {lineas: unknown[]})=>of({id:1}));
 TestBed.configureTestingModule({providers:[provideRouter([]),
  {provide:ActivatedRoute,useValue:{snapshot:{paramMap:parametros.value},paramMap:parametros}},
  {provide:ResumenEconomicoService,useValue:{obtener:()=>of(null)}},
  {provide:AuthService,useValue:{puede:()=>false}},
  {provide:VentaService,useValue:{obtener,reportePagina}},
  {provide:MantenimientoService,useValue:{deVenta}},
  {provide:FacturacionService,useValue:{estados:()=>of([]),opcionesNota,emitirNota}},
  {provide:DescargaService,useValue:{descargar,hoy:()=>"2026-12-11"}},
  {provide:CobranzaService,useValue:{}}
 ]});
 return {parametros,obtener,deVenta,reportePagina,descargar,emitirNota};
}

describe('Página de detalle de ventas',()=>{
 it('reúne los archivos en un solo comprobante y distingue Beta sin un panel de visitas vacío',async()=>{
  configurar('1',{deVenta:vi.fn(()=>of([]))});
  vi.spyOn(TestBed.inject(FacturacionService),'estados').mockReturnValue(of([{ventaId:1,porEmitir:null,notaCredito:null,reemplazados:[],
   comprobante:{id:1,numero:'F001-1',estado:'ACEPTADO',codigo:0,mensaje:'Aceptada',intentos:1,tieneXml:true,tieneCdr:true,simulado:false,rechazoDefinitivo:false,puedeReemplazar:false,fechaLimiteEnvio:null,fueraDePlazo:false},
   correo:{comprobanteId:1,ambienteEmision:'BETA',correoCliente:'cliente@example.com',motivoNoSeEnvia:'Comprobante de pruebas',ultimo:null,envios:0,ultimaAceptacionSmtp:null,historial:[]}
  }]));
  const f=TestBed.createComponent(VentaListComponent);await f.whenStable();
  const raiz=f.nativeElement as HTMLElement;
  expect(raiz.textContent).toContain('Aceptado en pruebas');
  expect(raiz.querySelectorAll('.documento-unico').length).toBe(1);
  for(const texto of ['PDF','Archivo tributario (XML)','Respuesta de SUNAT (CDR)']){
   expect(Array.from(raiz.querySelectorAll('button')).filter(b=>b.textContent?.trim()===texto).length).toBe(1);
  }
  expect(raiz.querySelector('.venta-mantenimientos')?.classList.contains('sin-visitas')).toBe(true);
  expect(raiz.textContent).not.toContain('Actualizar visitas');
  expect(raiz.textContent).not.toContain('Vigente sin IGV');f.destroy();
 });
 it('la lista enlaza al detalle y ya no se expande al pulsar una fila',async()=>{
  const {deVenta,obtener,descargar}=configurar();
  const f=TestBed.createComponent(VentaListComponent);await f.whenStable();
  const raiz=f.nativeElement as HTMLElement;
  expect(raiz.querySelector('a.detalle-accion')?.getAttribute('href')).toBe('/ventas/1');
  expect(raiz.querySelectorAll('a.detalle-accion').length).toBe(2);
  (raiz.querySelector('.venta-row') as HTMLElement).click();await f.whenStable();
  expect(raiz.querySelector('.venta-mantenimientos')).toBeNull();
  expect(raiz.querySelector('.detalle-pagina')).toBeNull();
  expect(deVenta).not.toHaveBeenCalled();expect(obtener).not.toHaveBeenCalled();
  Array.from(raiz.querySelectorAll('button')).find(b=>b.textContent?.trim()==='PDF')!.click();await f.whenStable();
  expect(descargar).toHaveBeenCalledOnce();
 });
 it('carga la venta directamente por URL y muestra fechas, técnico y enlace a la orden',async()=>{
  const {obtener,reportePagina,deVenta,parametros}=configurar('1');
  const f=TestBed.createComponent(VentaListComponent);await f.whenStable();
  const raiz=f.nativeElement as HTMLElement;
  expect(obtener).toHaveBeenCalledWith(1);expect(reportePagina).not.toHaveBeenCalled();
  expect(deVenta).toHaveBeenCalledWith(1);
  expect(raiz.querySelector('.filtros')).toBeNull();
  expect(raiz.querySelector('.detalle-pagina')).not.toBeNull();
  expect(raiz.textContent).toContain('28/02/2031');expect(raiz.textContent).toContain('Técnico de prueba');
  expect(raiz.querySelector('a[href="/servicios/ordenes/99"]')).not.toBeNull();
  expect(Array.from(raiz.querySelectorAll('a')).find(a=>a.textContent?.includes('Volver a ventas'))?.getAttribute('href')).toBe('/ventas');
  parametros.next(convertToParamMap({id:'2'}));await f.whenStable();
  expect(obtener).toHaveBeenLastCalledWith(2);expect(deVenta).toHaveBeenLastCalledWith(2);
  expect(raiz.textContent).toContain('Venta #2');
 });
 it('permite reintentar las visitas sin ocultar el detalle de la venta',async()=>{
  const deVenta=vi.fn().mockReturnValueOnce(throwError(()=>new Error('Sin conexión'))).mockReturnValue(of([]));
  configurar('3',{deVenta});
  const f=TestBed.createComponent(VentaListComponent);await f.whenStable();
  const raiz=f.nativeElement as HTMLElement;
  expect(raiz.textContent).toContain('No se pudieron cargar las visitas');
  expect(raiz.textContent).not.toContain('Esta venta no tiene visitas');
  Array.from(raiz.querySelectorAll('button')).find(b=>b.textContent?.trim()==='Reintentar')!.click();await f.whenStable();
  expect(deVenta).toHaveBeenCalledTimes(2);
  expect(raiz.textContent).toContain('Esta venta no tiene visitas de mantenimiento vinculadas.');
 });
 it('explica que la venta no existe y permite volver al reporte',async()=>{
  configurar('999',{obtener:vi.fn(()=>throwError(()=>({status:404})))});
  const f=TestBed.createComponent(VentaListComponent);await f.whenStable();
  const raiz=f.nativeElement as HTMLElement;
  expect(raiz.textContent).toContain('No se encontró esta venta.');
  expect(raiz.querySelector('.detalle-pagina')).toBeNull();
  expect(raiz.textContent).toContain('Volver a ventas');
 });
 it('rechaza identificadores inválidos sin consultar la API',async()=>{
  const {obtener}=configurar('abc');
  const f=TestBed.createComponent(VentaListComponent);await f.whenStable();
  expect(f.nativeElement.textContent).toContain('El número de venta no es válido.');
  expect(obtener).not.toHaveBeenCalled();
 });
 it('el diálogo distingue productos agotados y registra únicamente las unidades seleccionadas',async()=>{
  const {emitirNota}=configurar('491');
  const f=TestBed.createComponent(VentaListComponent);await f.whenStable();
  f.componentInstance.abrirParcial(15);await f.whenStable();
  const raiz=f.nativeElement as HTMLElement;
  const dialogo=raiz.querySelector('[role="dialog"]') as HTMLFormElement;
  expect(dialogo).not.toBeNull();
  const agotado=dialogo.querySelector('#devolver-2') as HTMLInputElement;
  expect(agotado.disabled).toBe(true);
  expect(dialogo.textContent).toContain('Ya devuelto por completo');
  dialogo.dispatchEvent(new Event('submit',{bubbles:true,cancelable:true}));await f.whenStable();
  expect(emitirNota).not.toHaveBeenCalled();
  expect(dialogo.querySelector('[role="alert"]')?.textContent).toContain('Indique al menos una unidad');
  const cantidad=dialogo.querySelector('#devolver-1') as HTMLInputElement;
  cantidad.value='1';cantidad.dispatchEvent(new Event('input'));await f.whenStable();
  expect(dialogo.textContent).toContain('1 unidad(es)');
  expect((dialogo.querySelector('input[type="checkbox"]') as HTMLInputElement).disabled).toBe(false);
  const motivo=dialogo.querySelector('#motivoParcial') as HTMLTextAreaElement;
  motivo.value='El cliente devuelve el equipo de prueba';motivo.dispatchEvent(new Event('input'));await f.whenStable();
  dialogo.dispatchEvent(new Event('submit',{bubbles:true,cancelable:true}));await f.whenStable();
  expect(emitirNota).toHaveBeenCalledOnce();
  expect(emitirNota.mock.calls[0][1].lineas).toEqual([{detalleVentaId:1,cantidad:1,reingresarStock:false}]);
 });
 it('Escape cierra la devolución y devuelve el foco sin registrar una nota',async()=>{
  const {emitirNota}=configurar('491');
  const f=TestBed.createComponent(VentaListComponent);await f.whenStable();
  const raiz=f.nativeElement as HTMLElement;
  const origen=Array.from(raiz.querySelectorAll('button')).find(b=>b.textContent?.trim()==='Actualizar estado SUNAT')!;origen.focus();
  f.componentInstance.abrirParcial(15);await f.whenStable();
  const dialogo=raiz.querySelector('[role="dialog"]') as HTMLFormElement;
  expect(document.activeElement).toBe(dialogo);
  dialogo.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true}));await f.whenStable();
  expect(raiz.querySelector('[role="dialog"]')).toBeNull();
  expect(document.activeElement).toBe(origen);expect(emitirNota).not.toHaveBeenCalled();
 });

});

describe('Indicadores pendientes de ventas',()=>{
 it('no presenta ceros antes de que termine la consulta',async()=>{
  const consulta=new Subject<unknown>();configurar(undefined,{reportePagina:vi.fn(()=>consulta)});
  const f=TestBed.createComponent(VentaListComponent);f.detectChanges();
  expect(f.nativeElement.querySelector('.agregados')).toBeNull();
  expect(f.nativeElement.textContent).toContain('Consultando indicadores de ventas');
  consulta.next({ventas:{contenido:[],total:0,totalPaginas:0},resumen:[],anuladas:0});consulta.complete();await f.whenStable();
  expect(f.nativeElement.querySelector('.agregados')).not.toBeNull();
 });
 it('un error no se presenta como resultado cero',async()=>{
  const consulta=new Subject<unknown>();configurar(undefined,{reportePagina:vi.fn(()=>consulta)});
  const f=TestBed.createComponent(VentaListComponent);f.detectChanges();
  consulta.error({status:503,error:{message:'Servicio temporalmente no disponible'}});await f.whenStable();
  expect(f.nativeElement.querySelector('.agregados')).toBeNull();
  expect(f.nativeElement.textContent).toContain('Servicio temporalmente no disponible');
 });
});

describe('Reporte de ventas sin mezclar datos de prueba', () => {
 it('envía el filtro al servidor y lo conserva al exportar', async () => {
  const {reportePagina,descargar}=configurar();
  const f=TestBed.createComponent(VentaListComponent);await f.whenStable();
  f.componentInstance.datos='SIN_MARCA';f.componentInstance.buscar();await f.whenStable();
  expect(reportePagina.mock.lastCall?.[0]).toMatchObject({datos:'SIN_MARCA'});
  f.componentInstance.exportarExcel();await f.whenStable();
  expect(descargar.mock.lastCall?.[2]).toMatchObject({datos:'SIN_MARCA'});
  expect(f.nativeElement.querySelector('.tabla-movil td[data-label="Acciones"] a')?.textContent).toContain('Ver detalle');
  f.destroy();
 });
});
