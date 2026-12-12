import { Component, input, output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ResultadoRecordatorio, estadoRecordatorio } from './recordatorio-cobranza';

@Component({selector:'app-resumen-recordatorios',imports:[CommonModule],
  templateUrl:'./resumen-recordatorios.html',styleUrl:'./resumen-recordatorios.css'})
export class ResumenRecordatoriosComponent {
  readonly ventaId=input.required<number>();readonly registros=input<ResultadoRecordatorio[]>([]);
  readonly cargando=input(false);readonly error=input('');readonly historial=output<void>();
  readonly estado=estadoRecordatorio;
}
