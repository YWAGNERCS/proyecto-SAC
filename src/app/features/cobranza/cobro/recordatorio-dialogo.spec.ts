import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { describe, it, expect, vi } from 'vitest';
import { CobranzaService } from './cobranza-service';
import { RecordatorioDialogoComponent } from './recordatorio-dialogo';
import { BorradorRecordatorio, ResultadoRecordatorio } from './recordatorio-cobranza';

const borrador:BorradorRecordatorio={ventaId:35,cliente:'Cliente de prueba',moneda:'SOLES',pagoPendienteJD:1360,
  constanciaPendiente:0,telefono:'',correo:'cliente@example.com',asunto:'Recordatorio de la venta #35',mensaje:'Saldo pendiente: S/ 1360.00.',revision:'a'.repeat(64)};
const aceptado:ResultadoRecordatorio={id:'prueba',estado:'ACEPTADO_SMTP',canal:'CORREO',destinatario:'cliente@example.com',
  asunto:borrador.asunto,fecha:'2026-12-11T10:00:00',mensaje:'El servidor de correo aceptó el mensaje. Esto no confirma su entrega en la bandeja del cliente.',enlace:null};
async function preparar(datos=borrador){
  const api={revisarRecordatorio:vi.fn().mockReturnValue(of(datos)),historialRecordatorios:vi.fn().mockReturnValue(of([])),
    confirmarRecordatorio:vi.fn().mockReturnValue(of(aceptado)),confirmarWhatsapp:vi.fn()};
  TestBed.configureTestingModule({imports:[RecordatorioDialogoComponent],providers:[provideRouter([]),{provide:CobranzaService,useValue:api}]});
  const fixture=TestBed.createComponent(RecordatorioDialogoComponent);fixture.componentRef.setInput('ventaId',35);await fixture.whenStable();
  return {api,fixture,pagina:fixture.componentInstance};
}
describe('Revisión manual de recordatorios',()=>{
  it('ambos exige los dos contactos y permite revisar mensajes separados sin enviar todavía',async()=>{
    const {pagina,api}=await preparar();pagina.canal='AMBOS';expect(pagina.valido()).toBe(false);
    pagina.telefono='999111222';expect(pagina.valido()).toBe(true);
    pagina.mensaje='Mensaje para WhatsApp';pagina.mensajeCorreo='Mensaje para correo';pagina.revisar();
    expect(pagina.texto('CORREO')).toBe('Mensaje para correo');expect(api.confirmarRecordatorio).not.toHaveBeenCalled();
    api.confirmarRecordatorio.mockImplementation((_venta:number,s:any)=>of({...aceptado,id:s.id,canal:s.canal,
      estado:s.canal==='CORREO'?'ACEPTADO_SMTP':'PREPARADO_WHATSAPP'}));
    pagina.confirmar();pagina.confirmar();
    expect(api.confirmarRecordatorio).toHaveBeenCalledTimes(2);
    const llamadas=api.confirmarRecordatorio.mock.calls.map(c=>c[1]);
    expect(llamadas[0].id).not.toBe(llamadas[1].id);
    expect(llamadas.find(s=>s.canal==='CORREO')?.mensaje).toBe('Mensaje para correo');
    expect(llamadas.find(s=>s.canal==='WHATSAPP')?.mensaje).toBe('Mensaje para WhatsApp');
    expect(pagina.resultados()).toHaveLength(2);
  });
  it('si falla un canal consulta y reintenta solo el pendiente con el mismo ID',async()=>{
    const {pagina,api}=await preparar();pagina.canal='AMBOS';pagina.telefono='999111222';
    api.confirmarRecordatorio.mockImplementation((_venta:number,s:any)=>s.canal==='CORREO'?throwError(()=>({status:0})):
      of({...aceptado,id:s.id,canal:'WHATSAPP',estado:'PREPARADO_WHATSAPP'}));
    pagina.revisar();pagina.confirmar();expect(pagina.incierto()).toBe(true);
    const idCorreo=api.confirmarRecordatorio.mock.calls[0][1].id;
    api.historialRecordatorios.mockReturnValue(of(pagina.resultados()));pagina.consultar();
    api.confirmarRecordatorio.mockImplementation((_venta:number,s:any)=>of({...aceptado,id:s.id}));
    pagina.confirmar();
    expect(api.confirmarRecordatorio).toHaveBeenCalledTimes(3);
    expect(api.confirmarRecordatorio.mock.calls[2][1]).toEqual(expect.objectContaining({id:idCorreo,canal:'CORREO'}));
    expect(pagina.resultados()).toHaveLength(2);
  });
  it('confirmar WhatsApp requiere una declaración explícita y no vuelve a enviar mensajes',async()=>{
    const {pagina,api}=await preparar();
    const wa:ResultadoRecordatorio={...aceptado,id:'wa',canal:'WHATSAPP',estado:'PREPARADO_WHATSAPP'};
    pagina.historial.set([wa]);pagina.confirmarWhatsapp(wa);
    expect(api.confirmarWhatsapp).not.toHaveBeenCalled();
    api.confirmarWhatsapp.mockReturnValue(of({...wa,estado:'WHATSAPP_CONFIRMADO',confirmadoPor:'Lucy'}));
    pagina.guardarConfirmacion();
    expect(api.confirmarWhatsapp).toHaveBeenCalledWith(35,'wa');
    expect(pagina.historial()[0].confirmadoPor).toBe('Lucy');
    expect(api.confirmarRecordatorio).not.toHaveBeenCalled();
  });
  it('ofrece correo aunque falte teléfono y no envía al abrir ni al revisar',async()=>{
    const {api,pagina,fixture}=await preparar();expect(pagina.canal).toBe('CORREO');
    pagina.correo='otro@example.com';pagina.mensaje='Texto editado <script>alert(1)</script>';pagina.revisar();fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Texto editado');
    expect(fixture.nativeElement.querySelector('script')).toBeNull();
    expect(api.confirmarRecordatorio).not.toHaveBeenCalled();
    pagina.confirmar();
    expect(api.confirmarRecordatorio).toHaveBeenCalledWith(35,expect.objectContaining({destinatario:'otro@example.com',mensaje:pagina.mensaje,confirmado:true}));
  });
  it('bloquea destinatarios inválidos y conserva el pendiente de constancia separado',async()=>{
    const {pagina,fixture}=await preparar({...borrador,pagoPendienteJD:0,constanciaPendiente:194,mensaje:'Solo falta la constancia de detracción.'});
    pagina.correo='lucy@empresa.test';expect(pagina.valido()).toBe(false);
    pagina.canal='WHATSAPP';pagina.telefono='abc';expect(pagina.valido()).toBe(false);
    pagina.telefono='999111222';pagina.asunto='';expect(pagina.valido()).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('Constancia por acreditar:');
    expect(fixture.nativeElement.textContent).toContain('194.00');
  });
  it('WhatsApp se prepara con enlace y no se presenta como mensaje enviado',async()=>{
    const {api,pagina,fixture}=await preparar();pagina.canal='WHATSAPP';pagina.telefono='999111222';
    api.confirmarRecordatorio.mockReturnValue(of({...aceptado,estado:'PREPARADO_WHATSAPP',canal:'WHATSAPP',enlace:'https://wa.me/51999111222?text=Hola',mensaje:'Preparado. SGE-JD no puede confirmar si lo enviaste.'}));
    pagina.revisar();pagina.confirmar();fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('WhatsApp preparado');
    expect(fixture.nativeElement.textContent).toContain('no puede confirmar si lo enviaste');
    expect(fixture.nativeElement.querySelector('a.btn-primary')?.getAttribute('href')).toContain('https://wa.me/');
  });
  it('impide doble confirmación y conserva el mismo identificador del intento',async()=>{
    const {api,pagina}=await preparar();const pendiente=new Subject<ResultadoRecordatorio>();api.confirmarRecordatorio.mockReturnValue(pendiente);
    pagina.revisar();pagina.confirmar();pagina.confirmar();expect(api.confirmarRecordatorio).toHaveBeenCalledTimes(1);
    expect(api.confirmarRecordatorio.mock.calls[0][1].id).toBe(pagina.id);
    pendiente.next(aceptado);pagina.confirmar();expect(api.confirmarRecordatorio).toHaveBeenCalledTimes(1);
  });
  it('ante un corte consulta el historial sin repetir el envío',async()=>{
    const {api,pagina}=await preparar();api.confirmarRecordatorio.mockReturnValue(throwError(()=>({status:0})));
    pagina.revisar();pagina.confirmar();expect(pagina.incierto()).toBe(true);pagina.confirmar();
    expect(api.confirmarRecordatorio).toHaveBeenCalledTimes(1);
    api.historialRecordatorios.mockReturnValue(of([{...aceptado,id:pagina.id}]));pagina.consultar();
    expect(pagina.resultado()?.estado).toBe('ACEPTADO_SMTP');expect(api.confirmarRecordatorio).toHaveBeenCalledTimes(1);
  });
  it('exige actualizar la revisión cuando el saldo cambió',async()=>{
    const {api,pagina}=await preparar();api.confirmarRecordatorio.mockReturnValue(throwError(()=>({status:409,error:{message:'El saldo cambió'}})));
    pagina.revisar();pagina.confirmar();expect(pagina.necesitaActualizar()).toBe(true);pagina.confirmar();
    expect(api.confirmarRecordatorio).toHaveBeenCalledTimes(1);
  });
  it('cancelar antes de confirmar no produce ningún envío',async()=>{
    const {api,pagina}=await preparar();const cerrar=vi.fn();pagina.cerrado.subscribe(cerrar);
    pagina.cerrar();expect(cerrar).toHaveBeenCalledOnce();expect(api.confirmarRecordatorio).not.toHaveBeenCalled();
  });
});
