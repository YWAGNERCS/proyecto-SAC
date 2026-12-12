import { Component, ElementRef, HostListener, OnDestroy, afterNextRender, inject, input, output } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { RouterLink } from '@angular/router';

export interface RevisionEmision {
  cliente:string; documentoCliente?:string|null; comprobante:string; ambiente:string;
  moneda:string; total:number; pago:string;
  productos:{nombre:string;cantidad:number;precio:number;descuento:number}[];
  porcentaje?:number|null; deposito?:number|null; neto:number; notas:string[];
}
@Component({
  selector:'app-revision-emision',imports:[DecimalPipe,RouterLink],
  template:`
    <div class="fondo-revision">
      <section class="revision" role="dialog" aria-modal="true" aria-labelledby="tituloRevisionEmision" [attr.aria-busy]="ocupado()">
        <header><h2 id="tituloRevisionEmision">{{soloRegistro()?'Revisar y guardar venta':'Revisar y emitir comprobante'}}</h2><p>Revise los datos antes de confirmar.</p></header>
        <div class="contenido">
          @if(soloRegistro()){<div class="ambiente" role="status"><strong>Solo se guardará la venta</strong><p>Después podrás enviar el comprobante desde SGE-JD o emitirlo en el portal SUNAT. Guardar ahora no genera ni envía el comprobante.</p></div>} @else {
          <div class="ambiente" [class.produccion]="datos().ambiente==='PRODUCCION'" role="status">
            @switch(datos().ambiente){
              @case('PRODUCCION'){<strong>Emisión real · SUNAT</strong><p>Al confirmar se emitirá el comprobante electrónico y se iniciará su envío a SUNAT.</p>}
              @case('BETA'){<strong>Ambiente de pruebas · SUNAT Beta</strong><p>Se enviará al servicio de pruebas. El comprobante no tiene validez tributaria.</p>}
              @case('SIMULADO'){<strong>Prueba simulada</strong><p>No se enviará a SUNAT ni tendrá validez tributaria.</p>}
              @default{<strong>No se pudo identificar el ambiente de emisión.</strong><p>Vuelva a revisar antes de emitir.</p>}
            }
          </div>
          }
          <dl><div><dt>Cliente</dt><dd>{{datos().cliente}}</dd></div>
            @if(datos().documentoCliente){<div><dt>Documento del cliente</dt><dd>{{datos().documentoCliente}}</dd></div>}
            <div><dt>Comprobante</dt><dd>{{datos().comprobante}} electrónica</dd></div>
            <div><dt>Forma de pago</dt><dd>{{datos().pago}}</dd></div>
          </dl>
          <div class="tabla"><table><thead><tr><th>Producto o servicio</th><th>Cant.</th><th>P. unitario sin IGV</th><th>Dscto.</th></tr></thead><tbody>
            @for(p of datos().productos;track $index){<tr><td>{{p.nombre}}</td><td>{{p.cantidad}}</td><td>{{simbolo()}} {{p.precio|number:'1.2-2'}}</td><td>{{p.descuento}} %</td></tr>}
          </tbody></table></div>
          <dl class="importes"><div class="total"><dt>Total con IGV</dt><dd>{{simbolo()}} {{datos().total|number:'1.2-2'}}</dd></div>
            @if(datos().porcentaje){<div><dt>Detracción</dt><dd>{{datos().porcentaje}} %</dd></div>
              <div><dt>Depósito al Banco de la Nación</dt><dd>S/ {{datos().deposito|number:'1.2-2'}}</dd></div>
              <div><dt>Pago directo a JD</dt><dd>{{simbolo()}} {{datos().neto|number:'1.2-2'}}</dd></div>
            } @else {<div><dt>Detracción</dt><dd>Sin detracción</dd></div>}
          </dl>
          @for(nota of datos().notas;track $index){<p class="nota">{{nota}}</p>}
          <p class="nota">Se registrará la venta.
            @if(descuentaStock()){Se descontarán las unidades de los productos que controlan existencias.}
            @else{Los materiales usados ya quedaron registrados al cerrar la orden.}
            @if(!soloRegistro() && datos().ambiente!=='SIMULADO'){La aceptación se mostrará cuando responda SUNAT.}
          </p>
          @if(error()){<p class="alert alert-danger" role="alert">{{error()}}</p>}
          @if(incierto()){<a routerLink="/ventas">Revisar ventas registradas</a>}
        </div>
        <footer><button id="volverRevisionEmision" type="button" class="btn btn-secondary" [disabled]="ocupado()" (click)="cancelado.emit()">Volver a revisar</button>
          <button type="button" class="btn btn-primary" [disabled]="ocupado()||incierto()||(!soloRegistro()&&!ambienteValido())" [class.en-proceso]="ocupado()" (click)="confirmado.emit()">
            {{ocupado()?'Guardando':textoConfirmar()}}
          </button></footer>
      </section>
    </div>
  `,
  styles:`.fondo-revision{position:fixed;inset:0;z-index:12000;background:rgba(8,27,44,.5);display:flex;align-items:center;justify-content:center;padding:20px}
    .revision{width:min(760px,100%);max-height:90dvh;background:var(--surface);color:var(--text-main);border:1px solid var(--border-color);border-radius:20px;display:flex;flex-direction:column;box-shadow:var(--shadow-lg)}
    header,footer{padding:20px 24px;flex-shrink:0}header{border-bottom:1px solid var(--border-color)}header h2{margin:0;font-size:1.2rem}header p{margin:6px 0 0;color:var(--text-muted)}
    .contenido{padding:20px 24px;overflow-y:auto}.ambiente{border:1px solid var(--info-border);background:var(--info-light);padding:14px;border-radius:12px}.ambiente p{margin:6px 0 0;line-height:1.5}.ambiente.produccion{border-color:var(--primary)}
    dl{margin:16px 0}dl div{display:flex;justify-content:space-between;gap:16px;margin:9px 0}dt{color:var(--text-muted)}dd{margin:0;text-align:right;font-weight:600;overflow-wrap:anywhere}.tabla{overflow:auto}table{width:100%;border-collapse:collapse;font-size:.88rem}th,td{padding:10px 8px;text-align:left;border-bottom:1px solid var(--border-color)}th{background:var(--surface-muted)}
    .total{font-size:1.1rem;padding:12px 0;border-bottom:1px solid var(--border-color)}.nota{font-size:.88rem;line-height:1.5;color:var(--text-muted)}footer{border-top:1px solid var(--border-color);display:flex;justify-content:flex-end;gap:12px;flex-wrap:wrap}
    @media(max-width:550px){.fondo-revision{padding:10px}header,footer,.contenido{padding:16px}footer button{width:100%}dl div{flex-direction:column;gap:4px}dd{text-align:left}}
  `,
})
export class RevisionEmisionComponent implements OnDestroy {
  readonly soloRegistro=input(false);
  readonly descuentaStock=input(true);
  readonly datos=input.required<RevisionEmision>();readonly ocupado=input(false);readonly error=input('');readonly incierto=input(false);
  readonly confirmado=output<void>();readonly cancelado=output<void>();
  private readonly host:ElementRef<HTMLElement>=inject(ElementRef);
  private anterior:HTMLElement|null=null;
  constructor(){afterNextRender(()=>{this.anterior=this.host.nativeElement.ownerDocument.activeElement as HTMLElement|null;this.host.nativeElement.querySelector<HTMLButtonElement>('#volverRevisionEmision')?.focus();});}
  ngOnDestroy(){if(this.anterior?.isConnected)this.anterior.focus();}
  simbolo(){return this.datos().moneda==='DOLARES'?'US$':'S/';}
  ambienteValido(){return ['PRODUCCION','BETA','SIMULADO'].includes(this.datos().ambiente);}
  textoConfirmar(){return this.soloRegistro()?'Confirmar y guardar venta':this.datos().ambiente==='PRODUCCION'?'Confirmar y enviar a SUNAT':this.datos().ambiente==='BETA'?'Confirmar y enviar a SUNAT (pruebas)':'Confirmar y emitir prueba';}
  @HostListener('document:keydown',['$event']) tecla(e:KeyboardEvent){
    if(e.key==='Escape'&&!this.ocupado()){e.preventDefault();this.cancelado.emit();}
    if(e.key!=='Tab')return;
    const botones=Array.from(this.host.nativeElement.querySelectorAll<HTMLElement>('button:not(:disabled),a[href]'));
    if(!botones.length){e.preventDefault();return;}
    const activo=this.host.nativeElement.ownerDocument.activeElement;
    if(e.shiftKey&&(activo===botones[0]||!this.host.nativeElement.contains(activo))){e.preventDefault();botones.at(-1)!.focus();}
    else if(!e.shiftKey&&(activo===botones.at(-1)||!this.host.nativeElement.contains(activo))){e.preventDefault();botones[0].focus();}
  }
}
