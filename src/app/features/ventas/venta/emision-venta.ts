import { Component, OnInit, inject, input, output, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { ApiService } from '../../../core/services/api-service';
import { DialogoFocoDirective } from '../../../core/layout/dialogo-foco';

export interface RevisionGuardada {
  huella:string; ambiente:string; canal:string|null; cliente:string; documento:string; direccion:string|null;
  moneda:string; total:number; deduccion:number|null; neto:number; pago:string; vencimiento:string|null;
  cuotas:{vencimiento:string;monto:number}[]; codigo:string|null; deposito:number|null;
  tipoDeduccion?:string; porcentaje?:number|null; pagadoAntes?:number;
  lineas:{id:number;descripcion:string;cantidad:number;precio:number;descuento:number;subtotal:number}[];
}
@Component({
  selector:'app-emision-venta',imports:[DecimalPipe,FormsModule,DialogoFocoDirective],
  template:`
    <section class="panel" aria-label="Emitir comprobante de esta venta">
      <h4>Pendiente de emitir comprobante</h4><p>La venta ya está guardada. Elige cómo emitir su factura o boleta.</p>
      <div class="acciones">
        <button class="btn btn-primary" type="button" (click)="abrirRevision()" [disabled]="ocupado() || datos()?.canal==='PORTAL' || incierto()">Enviar a SUNAT desde SGE-JD</button>
        <button class="btn btn-secondary" type="button" (click)="reservarPortal()" [disabled]="ocupado() || incierto()">Emitir en el portal SUNAT</button>
        <button class="btn btn-secondary" type="button" (click)="abrirVinculacion()" [disabled]="ocupado() || incierto()">Vincular comprobante emitido</button>
      </div>
      @if(datos()?.canal==='PORTAL') {
        <div class="aviso">Esta venta está reservada para el portal. SGE-JD no emitirá otro comprobante.
          <a href="https://www.sunat.gob.pe/sol.html" target="_blank" rel="noopener noreferrer">Abrir portal SUNAT</a>
          <p>Emite allí con las mismas descripciones, orden de productos, importes y cuotas de esta venta. Después vincula el XML original. El depósito de detracción se realiza aparte.</p>
          <label><input type="checkbox" [(ngModel)]="noEmitido" [disabled]="ocupado()" /> Confirmo que NO emití ningún comprobante en el portal.</label>
          <button type="button" class="btn btn-secondary" (click)="liberarPortal()" [disabled]="!noEmitido || ocupado() || incierto()">Volver a emisión desde SGE-JD</button>
        </div>
      }
      @if(ocupado()){<p role="status">Procesando…</p>}
      @if(error()){<p class="error-text" role="alert">{{error()}}</p>}
      @if(incierto()){<button type="button" class="btn btn-secondary" (click)="actualizado.emit()">Actualizar estado antes de repetir</button>}
    </section>
    @if(dialogo(); as modo) {
      <div class="fondo"><section class="dialogo" appDialogoFoco tabindex="-1" role="dialog" aria-modal="true" [attr.aria-labelledby]="'tituloEmision'+ventaId()" [bloqueado]="ocupado()" (cerrar)="cerrar()">
        <h3 [id]="'tituloEmision'+ventaId()">{{modo==='xml'?'Vincular comprobante emitido':'Revisar y enviar a SUNAT'}}</h3>
        @if(modo==='xml') {
          <p>Sube el XML original del portal SUNAT. Se comprobarán emisor, cliente, moneda, productos, importes, detracción y cuotas.</p>
          <label [for]="'xmlPortal'+ventaId()">XML del comprobante (hasta 5 MB)</label>
          <input [id]="'xmlPortal'+ventaId()" type="file" accept=".xml" (change)="seleccionarXml($event)" [disabled]="ocupado()" />
          <p class="aviso">El XML por sí solo no acredita la aceptación por SUNAT. Conserva también el PDF y la constancia del portal.</p>
        } @else if(datos(); as r) {
          <p class="aviso"><strong>{{r.ambiente==='PRODUCCION'?'Emisión real':r.ambiente==='BETA'?'SUNAT Beta: pruebas sin validez tributaria':r.ambiente==='SIMULADO'?'Simulado: sin envío a SUNAT':'Ambiente no configurado'}}</strong></p>
          <p>Documento del cliente: <strong>{{r.documento}}</strong>. Moneda: {{r.moneda==='DOLARES'?'Dólares':'Soles'}}.</p>
          <label [for]="'nombreEmision'+ventaId()">Razón social o nombre en el comprobante</label><input [id]="'nombreEmision'+ventaId()" class="form-control" maxlength="150" [(ngModel)]="nombre" [disabled]="ocupado()" />
          <label [for]="'direccionEmision'+ventaId()">Dirección en el comprobante</label><input [id]="'direccionEmision'+ventaId()" class="form-control" maxlength="200" [(ngModel)]="direccion" [disabled]="ocupado()" />
          <div class="tabla"><table class="table"><thead><tr><th>Descripción editable</th><th>Cantidad</th><th>Precio sin IGV</th><th>Descuento</th><th>Importe sin IGV</th></tr></thead><tbody>
            @for(l of r.lineas;track l.id;let i=$index){<tr><td><input class="form-control" [attr.aria-label]="'Descripción de la línea '+(i+1)" maxlength="150" [(ngModel)]="descripciones[i].descripcion" [disabled]="ocupado()" /></td><td>{{l.cantidad}}</td><td>{{l.precio|number:'1.2-2'}}</td><td>{{l.descuento}} %</td><td>{{l.subtotal|number:'1.2-2'}}</td></tr>}
          </tbody></table></div>
          <p>Puedes corregir nombre, dirección y descripciones. El RUC o DNI, las cantidades, los precios y los pagos corresponden a la venta ya registrada.</p>
          <p><strong>Total con IGV: {{r.total|number:'1.2-2'}}</strong> {{r.moneda==='DOLARES'?'USD':'PEN'}}.</p>
          <p>Pago: {{r.pago==='CREDITO'?'Crédito':'Contado'}}. @if(r.vencimiento){Vence: {{r.vencimiento}}.}</p>
          @if(r.pagadoAntes){<p>Ya pagado a JD antes de emitir: {{r.pagadoAntes|number:'1.2-2'}}.</p>}
          <p><strong>Pendiente a JD al emitir: {{r.neto|number:'1.2-2'}}.</strong> Este es el saldo que se declarará en las cuotas del comprobante.</p>
          @for(c of r.cuotas;track $index){<p>Cuota pendiente {{$index+1}}: {{c.monto|number:'1.2-2'}}, vence {{c.vencimiento}}.</p>}
          @if(r.deduccion){<p>{{r.tipoDeduccion==='RETENCION'?'Retención':'Detracción'}} @if(r.porcentaje){({{r.porcentaje}} %)}: {{r.deduccion|number:'1.2-2'}}. Se declara por separado del pago a JD.</p>}
          @if(r.deposito){<p>Depósito de detracción: S/ {{r.deposito|number:'1.2-2'}}. Código {{r.codigo}}.</p>}
        }
        @if(error()){<p class="error-text" role="alert">{{error()}}</p>}
        <footer><button class="btn btn-secondary" type="button" (click)="cerrar()" [disabled]="ocupado()">Cancelar</button>
          <button class="btn btn-primary" type="button" [disabled]="ocupado() || incierto() || (modo==='xml'?!archivoXml:!puedeConfirmar())" (click)="modo==='xml'?vincular():confirmar()">{{ocupado()?'Procesando…':modo==='xml'?'Confirmar vinculación':textoConfirmar()}}</button></footer>
      </section></div>
    }
  `,
  styles:`.panel{padding:20px;margin:20px 0;border:1px solid var(--border-color);border-left:4px solid var(--warning);border-radius:12px;background:var(--surface)}.acciones{display:flex;gap:12px;flex-wrap:wrap}.aviso{display:block;padding:14px;background:var(--surface-muted);border-radius:8px;margin:14px 0;line-height:1.6}.aviso a,.aviso label{display:block}.fondo{position:fixed;inset:0;background:rgba(8,27,44,.55);z-index:12000;display:flex;align-items:center;justify-content:center;padding:20px}.dialogo{background:var(--surface);color:var(--text-main);width:100%;max-width:1000px;max-height:90dvh;overflow:auto;border-radius:18px;padding:24px}.dialogo label{display:block;margin:14px 0 6px}.tabla{overflow:auto;margin-top:20px}.tabla input{min-width:230px}footer{display:flex;gap:12px;justify-content:flex-end;flex-wrap:wrap;margin-top:20px}@media(max-width:600px){.fondo{padding:8px}.dialogo{padding:16px}.acciones{flex-direction:column}}`,
})
export class EmisionVentaComponent implements OnInit {
  readonly ventaId=input.required<number>();readonly actualizado=output<void>();
  private readonly http=inject(HttpClient);private readonly api=inject(ApiService);
  readonly datos=signal<RevisionGuardada|null>(null);readonly ocupado=signal(false);readonly error=signal('');readonly incierto=signal(false);readonly dialogo=signal<'envio'|'xml'|null>(null);
  nombre='';direccion='';descripciones:{id:number;descripcion:string}[]=[];archivoXml:File|null=null;noEmitido=false;
  private url(a:string){return this.api.buildUrl('/v1/admin/facturacion/'+a);}
  ngOnInit(){this.cargar();}
  private aplicar(r:RevisionGuardada){this.datos.set(r);this.nombre=r.cliente;this.direccion=r.direccion??'';this.descripciones=r.lineas.map(l=>({id:l.id,descripcion:l.descripcion}));}
  private cargar(abrir=false){if(this.ocupado())return;this.ocupado.set(true);this.error.set('');this.http.get<RevisionGuardada>(this.url(`ventas/${this.ventaId()}/revision`)).subscribe({next:r=>{this.aplicar(r);this.ocupado.set(false);if(abrir)this.dialogo.set('envio');},error:e=>this.fallo(e)});}
  abrirRevision(){if(!this.incierto())this.cargar(true);}
  cerrar(){if(!this.ocupado())this.dialogo.set(null);}
  puedeConfirmar(){return !!this.datos()&&['PRODUCCION','BETA','SIMULADO'].includes(this.datos()!.ambiente)&&this.datos()?.canal!=='PORTAL'&&!!this.nombre.trim()&&this.nombre.trim().length<=150&&this.direccion.length<=200&&(this.datos()!.documento.length!==11||!!this.direccion.trim())&&this.descripciones.every(l=>l.descripcion.trim().length>0&&l.descripcion.trim().length<=150);}
  textoConfirmar(){return this.datos()?.ambiente==='PRODUCCION'?'Confirmar y enviar a SUNAT':this.datos()?.ambiente==='BETA'?'Confirmar y enviar a SUNAT (pruebas)':'Confirmar emisión simulada';}
  confirmar(){if(this.ocupado()||this.incierto()||!this.puedeConfirmar())return;const r=this.datos()!;this.ocupado.set(true);this.error.set('');this.http.post(this.url(`emitir/${this.ventaId()}`),{huella:r.huella,ambiente:r.ambiente,cliente:this.nombre.trim(),direccion:this.direccion.trim(),lineas:this.descripciones.map(l=>({...l,descripcion:l.descripcion.trim()}))}).subscribe({next:()=>this.terminar(),error:e=>this.fallo(e,true)});}
  reservarPortal(){if(this.ocupado()||this.incierto())return;this.ocupado.set(true);this.error.set('');this.http.post<RevisionGuardada>(this.url(`ventas/${this.ventaId()}/portal`),{}).subscribe({next:r=>{this.aplicar(r);this.ocupado.set(false);window.open('https://www.sunat.gob.pe/sol.html','_blank','noopener,noreferrer');},error:e=>this.fallo(e,true)});}
  liberarPortal(){if(!this.noEmitido||this.ocupado()||this.incierto())return;this.ocupado.set(true);this.error.set('');this.http.post<RevisionGuardada>(this.url(`ventas/${this.ventaId()}/liberar-portal`),{confirmaNoEmitido:true}).subscribe({next:r=>{this.aplicar(r);this.noEmitido=false;this.ocupado.set(false);},error:e=>this.fallo(e,true)});}
  abrirVinculacion(){
    if(this.ocupado()||this.incierto())return;this.archivoXml=null;this.error.set('');
    if(this.datos()?.canal==='PORTAL'){this.dialogo.set('xml');return;}
    // Si ya se emitió fuera del sistema, se reserva la venta sin abrir otra emisión en SUNAT.
    this.ocupado.set(true);
    this.http.post<RevisionGuardada>(this.url(`ventas/${this.ventaId()}/portal`),{}).subscribe({next:r=>{this.aplicar(r);this.ocupado.set(false);this.dialogo.set('xml');},error:e=>this.fallo(e,true)});
  }
  seleccionarXml(e:Event){this.archivoXml=(e.target as HTMLInputElement).files?.[0]??null;this.error.set('');if(this.archivoXml&&(!/\.xml$/i.test(this.archivoXml.name)||this.archivoXml.size>5*1024*1024)){this.archivoXml=null;this.error.set('Selecciona un XML original de hasta 5 MB.');}}
  vincular(){if(!this.archivoXml||this.ocupado()||this.incierto())return;this.ocupado.set(true);this.error.set('');const f=new FormData();f.append('archivo',this.archivoXml);this.http.post(this.url(`ventas/${this.ventaId()}/vincular-xml`),f).subscribe({next:()=>this.terminar(),error:e=>this.fallo(e,true)});}
  private terminar(){this.ocupado.set(false);this.dialogo.set(null);this.actualizado.emit();}
  private fallo(e:HttpErrorResponse,mutacion=false){this.ocupado.set(false);if(mutacion&&e.status===0)this.incierto.set(true);this.error.set(e.error?.message??(this.incierto()?'No se pudo confirmar el resultado. Actualiza el estado antes de repetir.':'No se pudo completar la operación. Vuelve a revisar.'));}
}
