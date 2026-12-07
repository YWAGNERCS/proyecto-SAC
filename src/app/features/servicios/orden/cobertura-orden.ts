import { Component, inject, input, output, signal, OnChanges } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { OrdenService } from './orden-service';
import { CONDICIONES_COBRO, CondicionCobro, OrdenTrabajo, etiquetaCobertura, esFacturable } from './orden.model';

@Component({selector:'app-cobertura-orden',imports:[ReactiveFormsModule,DatePipe],template:`
 <section class="card cobertura">
  <div class="cobertura-cabecera"><div><h2>Condición de cobro</h2><span class="badge" [class.badge-info]="esFacturable(orden())" [class.badge-neutral]="!esFacturable(orden())">{{ etiquetaCobertura(orden().condicionCobro) }}</span></div>
   @if(orden().estado !== 'CANCELADA' && !orden().ventaFacturadaId) { <button class="btn btn-sm btn-outline-secondary" type="button" (click)="editando.set(!editando())" [disabled]="guardando()">{{ editando() ? 'Cancelar cambio' : 'Cambiar condición' }}</button> }
  </div>
  @if(!esFacturable(orden())) { <p>Esta atención no genera una venta ni una deuda nueva. Los trabajos y materiales quedan registrados al cerrar la orden.</p> }
  @if(orden().motivoCobertura) { <p><strong>Motivo:</strong> {{ orden().motivoCobertura }}</p> }
  @if(orden().garantiaHasta) { <p class="muted">Garantía registrada del equipo hasta {{ orden().garantiaHasta | date:'dd/MM/yyyy' }}. Compruebe que la atención esté cubierta antes de elegir Garantía.</p> }
  @if(orden().coberturaPor) { <small class="muted">Último cambio por {{ orden().coberturaPor }} · {{ orden().coberturaFecha | date:'dd/MM/yyyy HH:mm' }}</small> }
  @if(error()) { <p class="alert alert-danger" role="alert">{{ error() }}</p> }
  @if(editando()) {
   <form [formGroup]="form" (ngSubmit)="guardar()" novalidate>
    <label class="form-label" for="coberturaDetalle">¿Cómo se cubre esta atención?</label>
    <select id="coberturaDetalle" class="form-select" formControlName="condicionCobro">@for(c of condiciones;track c.valor){<option [value]="c.valor">{{ c.etiqueta }}</option>}</select>
    @for(c of condiciones;track c.valor){@if(form.controls.condicionCobro.value===c.valor){<p class="muted">{{ c.ayuda }}</p>}}
    @if(form.controls.condicionCobro.value!=='FACTURABLE') {
     <label class="form-label" for="motivoCoberturaDetalle">Motivo o acuerdo *</label>
     <textarea class="form-control" id="motivoCoberturaDetalle" formControlName="motivoCobertura" rows="2" maxlength="300"></textarea>
     <small class="muted">Entre 5 y 300 caracteres.</small>
    }
    <div class="cobertura-botones"><button type="submit" class="btn btn-primary" [disabled]="guardando()" [class.en-proceso]="guardando()" [attr.aria-busy]="guardando()">{{ guardando() ? 'Guardando' : 'Guardar condición' }}</button></div>
   </form>
  }
 </section>`,styles:`.cobertura{padding:20px;margin:20px 0}.cobertura h2{font-size:1.05rem;margin:0 0 8px}.cobertura-cabecera{display:flex;justify-content:space-between;align-items:center;gap:16px;flex-wrap:wrap}.cobertura p{font-size:.88rem;margin:12px 0}.cobertura form{border-top:1px solid var(--border);padding-top:18px;margin-top:18px}.cobertura-botones{display:flex;justify-content:flex-end;margin-top:16px}`})
export class CoberturaOrdenComponent implements OnChanges {
 readonly orden=input.required<OrdenTrabajo>(); readonly actualizada=output<OrdenTrabajo>();
 private readonly api=inject(OrdenService); private readonly fb=inject(FormBuilder);
 readonly editando=signal(false); readonly guardando=signal(false); readonly error=signal('');
 readonly condiciones=CONDICIONES_COBRO; readonly etiquetaCobertura=etiquetaCobertura; readonly esFacturable=esFacturable;
 readonly form=this.fb.nonNullable.group({condicionCobro:this.fb.nonNullable.control<CondicionCobro>('FACTURABLE',Validators.required),motivoCobertura:['',Validators.maxLength(300)]});
 ngOnChanges(){this.form.reset({condicionCobro:this.orden().condicionCobro ?? 'FACTURABLE',motivoCobertura:this.orden().motivoCobertura ?? ''});}
 guardar(){
  if(this.guardando())return;
  const valor=this.form.getRawValue();const motivo=valor.motivoCobertura.trim();
  if(this.form.invalid || (valor.condicionCobro!=='FACTURABLE' && motivo.length<5)){this.error.set('Explique la cobertura o el motivo de no cobrar (5 a 300 caracteres).');return;}
  this.error.set('');this.guardando.set(true);
  this.api.cobertura(this.orden().id,valor.condicionCobro,valor.condicionCobro==='FACTURABLE'?null:motivo).subscribe({
   next:orden=>{this.guardando.set(false);this.editando.set(false);this.actualizada.emit(orden);},
   error:e=>{this.guardando.set(false);this.error.set(e.error?.message ?? 'No se pudo guardar la condición de cobro.');}
  });
 }
}
