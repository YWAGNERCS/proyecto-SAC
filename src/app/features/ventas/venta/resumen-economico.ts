import { Component, DestroyRef, OnChanges, inject, input, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { ResumenEconomicoService, ResumenEconomico } from './resumen-economico-service';

@Component({selector:'app-resumen-economico',imports:[DecimalPipe,RouterLink],template:`
<section class="economia" aria-labelledby="tituloEconomia">
 <header><div><h3 id="tituloEconomia">Resumen del pago</h3></div><button type="button" class="btn btn-sm btn-outline-secondary" (click)="cargar()" [disabled]="cargando()">Actualizar importes</button></header>
 @if(cargando()){<p class="muted" role="status">Consultando cobros y reembolsos…</p>}
 @else if(error()) {<p class="alert alert-danger" role="alert">{{ error() }}</p><button type="button" class="btn btn-secondary" (click)="cargar()">Reintentar resumen</button>}
 @else if(resumen();as r) {
  <div class="economia-principal">
   <div><span>Total de venta · con IGV</span><strong>{{ simbolo(r) }} {{ r.importeVigente | number:'1.2-2' }}</strong></div>
   <div><span>Pagado</span><strong>{{ simbolo(r) }} {{ r.pagosAplicados | number:'1.2-2' }}</strong>
    @if(r.deduccionesRegistradas>0){<small>Incluye {{ simbolo(r) }} {{ r.deduccionesRegistradas | number:'1.2-2' }} acreditados mediante constancias.</small>}
    @if(r.contadoDeclarado){<small>Declarado al registrar la venta al contado.</small>}
   </div>
   <div><span>Saldo pendiente</span><strong>{{ simbolo(r) }} {{ r.saldoVenta | number:'1.2-2' }}</strong></div>
  </div>
  @if(r.deduccionesPendientes>0){<p class="economia-aviso" role="status"><strong>Pendiente de acreditar: {{ simbolo(r) }} {{ r.deduccionesPendientes | number:'1.2-2' }} de detracción / retención.</strong> Está incluido en el saldo pendiente, aunque el pago a JD sea al contado. <a routerLink="/cobranza" [queryParams]="{clienteId:r.clienteId}">Registrar constancia en Cobranza →</a></p>}
  @if(r.reembolsosPendientes>0){<div class="economia-aviso" role="status">Pendiente de devolver al cliente: <strong>{{ simbolo(r) }} {{ r.reembolsosPendientes | number:'1.2-2' }}</strong>. Un saldo por cobrar de cero no significa que el reembolso esté realizado. <a routerLink="/cobranza" [queryParams]="{vista:'DEVOLUCIONES',clienteId:r.clienteId}">Ver reembolsos en Cobranza →</a></div>}
  <details class="economia-detalle"><summary>Ver detalle económico</summary>
  <div class="economia-operacion">
   <div><span>Venta original · con IGV</span><strong>{{ simbolo(r) }} {{ r.importeOriginal | number:'1.2-2' }}</strong></div>
   <span class="operador" aria-hidden="true">−</span>
   <div><span>Reducción de la venta</span><strong>{{ simbolo(r) }} {{ (r.creditoDevoluciones + r.ajusteAnulacion) | number:'1.2-2' }}</strong></div>
   <span class="operador" aria-hidden="true">=</span>
   <div class="importe-vigente"><span>Total actual · con IGV</span><strong>{{ simbolo(r) }} {{ r.importeVigente | number:'1.2-2' }}</strong></div>
  </div>
  @if(r.ajusteAnulacion>0){<p class="economia-nota">Reducción por devolución de productos: {{ simbolo(r) }} {{ r.creditoDevoluciones | number:'1.2-2' }}. Ajuste comercial por anulación: {{ simbolo(r) }} {{ r.ajusteAnulacion | number:'1.2-2' }}. El documento original se conserva.</p>}
  <div class="economia-grid">
   <div class="economia-cifra"><span>{{ r.contadoDeclarado ? 'Pago de contado declarado' : 'Dinero recibido por JD' }}</span><strong>{{ r.dineroRecibidoJD!==null ? simbolo(r)+' '+(r.dineroRecibidoJD | number:'1.2-2') : 'Sin desglose' }}</strong><small>Antes de reembolsos. Las constancias tributarias se muestran aparte.</small></div>
   <div class="economia-cifra"><span>Detracción / retención registrada</span><strong>{{ simbolo(r) }} {{ r.deduccionesRegistradas | number:'1.2-2' }}</strong><small>Importe aplicado mediante constancias; no es dinero recibido directamente por JD.</small></div>
   <div class="economia-cifra"><span>Dinero ya reembolsado</span><strong>{{ simbolo(r) }} {{ r.reembolsosRealizados | number:'1.2-2' }}</strong><small>Reembolsos registrados como efectuados en Cobranza.</small></div>
   <div class="economia-cifra" [class.reembolso-pendiente]="r.reembolsosPendientes>0"><span>Dinero pendiente de devolver</span><strong>{{ simbolo(r) }} {{ r.reembolsosPendientes | number:'1.2-2' }}</strong><small>Emitir una nota de crédito no registra la entrega del dinero.</small>
    @if(r.reembolsosPendientes>0){<a routerLink="/cobranza" [queryParams]="{vista:'DEVOLUCIONES',clienteId:r.clienteId}">Ver reembolsos en Cobranza →</a>}
   </div>
   <div class="economia-cifra"><span>Dinero neto que conserva JD</span><strong>{{ r.dineroNetoJD!==null ? simbolo(r)+' '+(r.dineroNetoJD | number:'1.2-2') : 'Sin desglose' }}</strong><small>Dinero recibido menos reembolsos efectuados. Aún incluye los reembolsos pendientes.</small></div>
   <div class="economia-cifra"><span>Pendiente de pago a JD</span><strong>{{ simbolo(r) }} {{ r.saldoPorCobrarJD | number:'1.2-2' }}</strong><small>Además, {{ simbolo(r) }} {{ r.deduccionesPendientes | number:'1.2-2' }} de detracción / retención pendiente de acreditar.</small></div>
  </div>
  <p class="economia-nota">Importe aplicado al saldo de la venta: <strong>{{ simbolo(r) }} {{ r.pagosAplicados | number:'1.2-2' }}</strong> (incluye constancias). Saldo total pendiente: <strong>{{ simbolo(r) }} {{ r.saldoVenta | number:'1.2-2' }}</strong>.</p>
  @if(r.contadoDeclarado){<p class="economia-nota">El pago directo a JD se declaró al registrar la venta al contado. La detracción o retención solo se acredita al registrar su constancia; no se considera dinero recibido por JD. @if(!r.desgloseDisponible){No hay información suficiente para separar lo recibido por JD de la deducción.}</p>}
  </details>
 }
</section>`,styleUrl:'./resumen-economico.css'})
export class ResumenEconomicoComponent implements OnChanges {
 readonly ventaId=input.required<number>();private readonly api=inject(ResumenEconomicoService);
 private readonly destroyRef=inject(DestroyRef);private peticion?:Subscription;
 readonly resumen=signal<ResumenEconomico|null>(null);readonly cargando=signal(false);readonly error=signal('');
 constructor(){this.destroyRef.onDestroy(()=>this.peticion?.unsubscribe());}
 ngOnChanges(){this.cargar();}
 simbolo(r:ResumenEconomico){return r.moneda==='DOLARES'?'US$':'S/';}
 cargar(){
  this.peticion?.unsubscribe();this.cargando.set(true);this.error.set('');this.resumen.set(null);
  this.peticion=this.api.obtener(this.ventaId()).subscribe({next:r=>{this.resumen.set(r);this.cargando.set(false);},error:()=>{this.error.set('No se pudo consultar el resumen económico. No se mostrarán importes incompletos.');this.cargando.set(false);}});
 }
}
