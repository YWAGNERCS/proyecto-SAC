import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { EmisionVentaComponent, RevisionGuardada } from './emision-venta';

const revision:RevisionGuardada={huella:'revisada',ambiente:'BETA',canal:null,cliente:'Cliente ejemplo',documento:'20987654321',direccion:'Dirección original',moneda:'SOLES',total:118,deduccion:null,neto:118,pago:'CONTADO',vencimiento:null,cuotas:[],codigo:null,deposito:null,lineas:[{id:10,descripcion:'Equipo de ejemplo',cantidad:1,precio:100,descuento:0,subtotal:100}]};
describe('Emisión de una venta ya guardada',()=>{
  let http:HttpTestingController;
  beforeEach(()=>{TestBed.configureTestingModule({providers:[provideHttpClient(),provideHttpClientTesting()]});http=TestBed.inject(HttpTestingController);});
  afterEach(()=>{http.verify();vi.restoreAllMocks();});
  async function preparar(datos=revision){const f=TestBed.createComponent(EmisionVentaComponent);f.componentRef.setInput('ventaId',1);f.detectChanges();http.expectOne(r=>r.url.endsWith('/ventas/1/revision')).flush(datos);await f.whenStable();return {f,c:f.componentInstance};}
  it('muestra las tres opciones y consultar no inicia ninguna emisión',async()=>{
    const {f}=await preparar();expect(f.nativeElement.textContent).toContain('Enviar a SUNAT desde SGE-JD');expect(f.nativeElement.textContent).toContain('Emitir en el portal SUNAT');expect(f.nativeElement.textContent).toContain('Vincular comprobante emitido');http.expectNone(r=>r.method==='POST');
  });
  it('permite corregir los textos y confirma solo una vez con la revisión del servidor',async()=>{
    const {f,c}=await preparar();c.abrirRevision();http.expectOne(r=>r.url.endsWith('/revision')).flush({...revision,tipoDeduccion:'DETRACCION',porcentaje:12,deduccion:14.16,neto:103.84});await f.whenStable();
    expect(f.nativeElement.querySelector('[role="dialog"]').textContent).toContain('sin validez tributaria');
    expect(f.nativeElement.querySelector('[role="dialog"]').textContent).toContain('(12 %)');
    c.nombre='Cliente corregido';c.direccion='Dirección corregida';c.descripciones[0].descripcion='Equipo revisado';
    c.confirmar();c.confirmar();const r=http.expectOne(r=>r.url.endsWith('/emitir/1'));
    expect(r.request.body).toEqual({huella:'revisada',ambiente:'BETA',cliente:'Cliente corregido',direccion:'Dirección corregida',lineas:[{id:10,descripcion:'Equipo revisado'}]});
    const actualizado=vi.fn();c.actualizado.subscribe(actualizado);r.flush({id:90});expect(actualizado).toHaveBeenCalledOnce();expect(c.dialogo()).toBeNull();
  });
  it('reserva la vía portal antes de abrirlo y bloquea el envío desde SGE-JD',async()=>{
    const {f,c}=await preparar();const abrir=vi.spyOn(window,'open').mockReturnValue(null);c.reservarPortal();expect(abrir).not.toHaveBeenCalled();
    http.expectOne(r=>r.url.endsWith('/portal')).flush({...revision,canal:'PORTAL'});await f.whenStable();
    expect(abrir).toHaveBeenCalledWith('https://www.sunat.gob.pe/sol.html','_blank','noopener,noreferrer');
    const boton=Array.from(f.nativeElement.querySelectorAll('button')).find((b:any)=>b.textContent.includes('Enviar a SUNAT')) as HTMLButtonElement;expect(boton.disabled).toBe(true);
    c.confirmar();http.expectNone(r=>r.url.endsWith('/emitir/1'));
    c.liberarPortal();http.expectNone(r=>r.url.endsWith('/liberar-portal'));c.noEmitido=true;c.liberarPortal();
    const liberar=http.expectOne(r=>r.url.endsWith('/liberar-portal'));expect(liberar.request.body).toEqual({confirmaNoEmitido:true});liberar.flush(revision);
  });
  it('separa el pago previo de las cuotas pendientes que se declararán',async()=>{
    const {f,c}=await preparar();c.abrirRevision();
    http.expectOne(r=>r.url.endsWith('/revision')).flush({...revision,total:944,neto:604,pagadoAntes:302,pago:'CREDITO',deduccion:38,porcentaje:4,tipoDeduccion:'DETRACCION',cuotas:[{monto:302,vencimiento:'2027-01-12'},{monto:302,vencimiento:'2027-02-12'}]});
    await f.whenStable();const texto=f.nativeElement.querySelector('[role="dialog"]').textContent;
    expect(texto).toContain('Ya pagado a JD antes de emitir: 302.00');
    expect(texto).toContain('Pendiente a JD al emitir: 604.00');
    expect(texto).toContain('Cuota pendiente 2');expect(texto).not.toContain('Cuota pendiente 3');
  });
  it('vincula el XML a esta venta sin crear otra venta ni enviar a SUNAT',async()=>{
    const {c}=await preparar({...revision,canal:'PORTAL'});c.abrirVinculacion();expect(c.dialogo()).toBe('xml');
    c.seleccionarXml({target:{files:[new File(['datos'],'incorrecto.xlsx')]}} as unknown as Event);expect(c.archivoXml).toBeNull();
    const archivo=new File(['<Invoice/>'],'portal.xml',{type:'application/xml'});c.seleccionarXml({target:{files:[archivo]}} as unknown as Event);
    c.vincular();c.vincular();const r=http.expectOne(r=>r.url.endsWith('/ventas/1/vincular-xml'));expect(r.request.body.get('archivo')).toBe(archivo);r.flush({id:90});
    http.expectNone(r=>r.url.endsWith('/directa')||r.url.endsWith('/emitir/1'));
  });
  it('no repite una confirmación cuando se perdió la respuesta',async()=>{
    const {c}=await preparar();c.confirmar();http.expectOne(r=>r.url.endsWith('/emitir/1')).error(new ProgressEvent('error'));expect(c.incierto()).toBe(true);c.confirmar();c.reservarPortal();http.expectNone(r=>r.method==='POST');
  });
  it('permite vincular un XML ya emitido sin abrir una nueva emisión en el portal',async()=>{
    const {c}=await preparar();const abrir=vi.spyOn(window,'open').mockReturnValue(null);
    c.abrirVinculacion();http.expectOne(r=>r.url.endsWith('/portal')).flush({...revision,canal:'PORTAL'});
    expect(c.dialogo()).toBe('xml');expect(abrir).not.toHaveBeenCalled();http.expectNone(r=>r.url.endsWith('/emitir/1'));
  });
});
