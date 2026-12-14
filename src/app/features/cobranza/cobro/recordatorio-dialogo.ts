import { DialogoFocoDirective } from '../../../core/layout/dialogo-foco';
import { Component, DestroyRef, OnChanges, inject, input, output, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { forkJoin, of, catchError } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CobranzaService } from './cobranza-service';
import { BorradorRecordatorio, ResultadoRecordatorio, estadoRecordatorio } from './recordatorio-cobranza';

type Canal='WHATSAPP'|'CORREO';
@Component({selector:'app-recordatorio-cobranza',imports:[DialogoFocoDirective,CommonModule,FormsModule,RouterLink],
  templateUrl:'./recordatorio-dialogo.html',styleUrl:'./recordatorio-dialogo.css'})
export class RecordatorioDialogoComponent implements OnChanges {
  readonly ventaId=input.required<number>();readonly soloHistorial=input(false);
  readonly cerrado=output<void>();readonly actualizado=output<void>();
  private readonly api=inject(CobranzaService);private readonly destroy=inject(DestroyRef);
  readonly borrador=signal<BorradorRecordatorio|null>(null);readonly historial=signal<ResultadoRecordatorio[]>([]);
  readonly resultado=signal<ResultadoRecordatorio|null>(null);readonly resultados=signal<ResultadoRecordatorio[]>([]);
  readonly cargando=signal(false);readonly enviando=signal(false);readonly error=signal('');
  readonly revisando=signal(false);readonly incierto=signal(false);readonly necesitaActualizar=signal(false);
  readonly confirmarEnvio=signal<ResultadoRecordatorio|null>(null);
  canal:Canal|'AMBOS'='WHATSAPP';telefono='';correo='';asunto='';mensaje='';mensajeCorreo='';id='';
  private ids:Record<Canal,string>={WHATSAPP:'',CORREO:''};
  readonly estado=estadoRecordatorio;
  ngOnChanges(){this.cargar();}
  cargar(){
    if(this.enviando())return;
    this.cargando.set(true);this.error.set('');this.borrador.set(null);this.resultado.set(null);this.resultados.set([]);
    this.revisando.set(false);this.incierto.set(false);this.necesitaActualizar.set(false);this.confirmarEnvio.set(null);
    if(this.soloHistorial()){
      this.api.historialRecordatorios(this.ventaId()).pipe(takeUntilDestroyed(this.destroy)).subscribe({next:h=>{
        this.historial.set(h);this.cargando.set(false);
      },error:()=>{this.error.set('No se pudo consultar el historial. Intenta actualizar.');this.cargando.set(false);}});
      return;
    }
    forkJoin({borrador:this.api.revisarRecordatorio(this.ventaId()),historial:this.api.historialRecordatorios(this.ventaId())})
      .pipe(takeUntilDestroyed(this.destroy)).subscribe({next:r=>{
        this.borrador.set(r.borrador);this.historial.set(r.historial);this.telefono=r.borrador.telefono;this.correo=r.borrador.correo;
        this.canal=this.telefono?'WHATSAPP':this.correo?'CORREO':'WHATSAPP';this.asunto=r.borrador.asunto;
        this.mensaje=this.mensajeCorreo=r.borrador.mensaje;this.id=crypto.randomUUID();
        this.ids={WHATSAPP:crypto.randomUUID(),CORREO:crypto.randomUUID()};this.cargando.set(false);
      },error:e=>{this.error.set(e.error?.message??'No se pudo consultar el saldo actual. Intenta actualizar.');this.cargando.set(false);}});
  }
  canales():Canal[]{return this.canal==='AMBOS'?['CORREO','WHATSAPP']:[this.canal];}
  idCanal(c:Canal){return this.canal==='AMBOS'?this.ids[c]:this.id;}
  texto(c:Canal){return this.canal==='AMBOS'&&c==='CORREO'?this.mensajeCorreo:this.mensaje;}
  destinatario(c:Canal|'AMBOS'=this.canal){return (c==='CORREO'?this.correo:c==='WHATSAPP'?this.telefono:`${this.correo} · ${this.telefono}`).trim();}
  contactoValido(c?:Canal):boolean {
    if(!c)return this.canales().every(canal=>this.contactoValido(canal));
    const d=this.destinatario(c);let n=d.replace(/\D/g,'');if(n.length===9)n='51'+n;
    return c==='CORREO'?/^[^\s@<>,;]+@[^\s@<>,;]+\.[^\s@<>,;]+$/.test(d)&&!/[.](test|invalid|example)$/i.test(d)
      :/^[+0-9() .-]+$/.test(d)&&/^[1-9][0-9]{8,14}$/.test(n);
  }
  valido(){return this.contactoValido()&&this.canales().every(c=>this.texto(c).trim().length>0&&new TextEncoder().encode(this.texto(c)).length<=4000)
    &&(this.canal==='WHATSAPP'||(this.asunto.trim().length>0&&this.asunto.length<=180&&!/[\r\n]/.test(this.asunto)));}
  revisar(){if(this.valido()){this.error.set('');this.revisando.set(true);}}
  private registrar(r:ResultadoRecordatorio){
    this.resultado.set(r);this.resultados.update(all=>[...all.filter(x=>x.id!==r.id),r]);
    this.historial.update(h=>[r,...h.filter(x=>x.id!==r.id)].slice(0,10));this.actualizado.emit();
  }
  confirmar(){
    const b=this.borrador();if(!b||!this.revisando()||!this.valido()||this.enviando()||this.incierto()||this.necesitaActualizar())return;
    const pendientes=this.canales().filter(c=>!this.resultados().some(r=>r.id===this.idCanal(c)));
    if(!pendientes.length)return;
    this.enviando.set(true);this.error.set('');
    // Independent IDs preserve successes when the other channel fails.
    forkJoin(pendientes.map(c=>this.api.confirmarRecordatorio(this.ventaId(),{
      id:this.idCanal(c),canal:c,destinatario:this.destinatario(c),asunto:c==='CORREO'?this.asunto.trim():b.asunto,
      mensaje:this.texto(c).trim(),revision:b.revision,confirmado:true,
    }).pipe(catchError(error=>of({error,canal:c}))))).pipe(takeUntilDestroyed(this.destroy)).subscribe(all=>{
      const errores:string[]=[];
      for(const item of all){
        if('error' in item){const e=item.error;
          if(e.status===0||e.status>=500)this.incierto.set(true);
          if(e.status===409)this.necesitaActualizar.set(true);
          errores.push(`${item.canal==='CORREO'?'Correo':'WhatsApp'}: ${e.error?.message??'No se pudo confirmar el resultado.'}`);
        }else this.registrar(item);
      }
      this.error.set(errores.join(' '));this.enviando.set(false);
    });
  }
  consultar(){
    if(this.enviando())return;this.enviando.set(true);
    this.api.historialRecordatorios(this.ventaId()).pipe(takeUntilDestroyed(this.destroy)).subscribe({next:h=>{
      this.historial.set(h);for(const c of this.canales()){const r=h.find(x=>x.id===this.idCanal(c));if(r)this.registrar(r);}
      this.enviando.set(false);this.incierto.set(false);
      const missing=this.canales().some(c=>!this.resultados().some(r=>r.id===this.idCanal(c)));
      this.error.set(missing?'Hay un canal sin intento registrado. Puedes confirmar solo el que falta; el otro no se reenviará.':'');
    },error:()=>{this.enviando.set(false);this.error.set('No se pudo consultar el resultado. No prepares otro envío hasta comprobarlo.');}});
  }
  confirmarWhatsapp(r:ResultadoRecordatorio){
    if(this.enviando()||r.estado!=='PREPARADO_WHATSAPP')return;
    this.confirmarEnvio.set(r);
  }
  guardarConfirmacion(){
    const r=this.confirmarEnvio();if(!r||this.enviando())return;
    this.enviando.set(true);this.error.set('');
    this.api.confirmarWhatsapp(this.ventaId(),r.id).pipe(takeUntilDestroyed(this.destroy)).subscribe({next:actual=>{
      this.historial.update(h=>h.map(x=>x.id===actual.id?actual:x));
      this.resultados.update(all=>all.map(x=>x.id===actual.id?actual:x));
      if(this.resultado()?.id===actual.id)this.resultado.set(actual);
      this.confirmarEnvio.set(null);this.enviando.set(false);this.actualizado.emit();
    },error:()=>{this.enviando.set(false);this.error.set('No se pudo guardar la confirmación. Consulta el historial antes de volver a intentarlo.');}});
  }
  faltanCanales(){return this.canales().some(c=>!this.resultados().some(r=>r.id===this.idCanal(c)));}
  cerrar(){if(!this.enviando())this.cerrado.emit();}
}
