import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { ApiService } from '../../../core/services/api-service';
export interface ResumenEconomico {
 ventaId:number;clienteId:number;moneda:'SOLES'|'DOLARES';
 importeOriginal:number;creditoDevoluciones:number;ajusteAnulacion:number;importeVigente:number;pagosAplicados:number;
 dineroRecibidoJD:number|null;deduccionesRegistradas:number;reembolsosRealizados:number;
 reembolsosPendientes:number;dineroNetoJD:number|null;saldoVenta:number;saldoPorCobrarJD:number;
 deduccionesPendientes:number;contadoDeclarado:boolean;desgloseDisponible:boolean;
}
@Injectable({providedIn:'root'})
export class ResumenEconomicoService {
 private readonly http=inject(HttpClient);private readonly api=inject(ApiService);
 obtener(id:number){return this.http.get<ResumenEconomico>(this.api.buildUrl(`/v1/admin/cobranza/ventas/${id}/resumen-economico`));}
}
