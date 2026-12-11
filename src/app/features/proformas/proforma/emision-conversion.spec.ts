import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject } from 'rxjs';
import { proveedorTasasDetraccion } from '../../../core/services/tasas-detraccion.testing';
import { AuthService } from '../../../core/auth/auth.service';
import { DescargaService } from '../../../core/services/descarga-service';
import { ClienteService } from '../../clientes/cliente/cliente-service';
import { VentaService } from '../../ventas/venta/venta-service';
import { ProformaService } from './proforma-service';
import { ProformaListComponent } from './proforma-list';

describe('Revisión de emisión desde cotización',()=>{
  it('solo convierte tras confirmar el resumen y conserva el ambiente revisado',async()=>{
    const convertir=vi.fn().mockReturnValue(new Subject<never>());
    TestBed.configureTestingModule({providers:[provideRouter([]),proveedorTasasDetraccion,
      {provide:AuthService,useValue:{puede:()=>false}},
      {provide:DescargaService,useValue:{}},
      {provide:ClienteService,useValue:{listarTodos:()=>of([])}},
      {provide:ProformaService,useValue:{listarPagina:()=>of({contenido:[],pagina:0,tamano:20,total:0,totalPaginas:0})}},
      {provide:VentaService,useValue:{convertirDesdeProforma:convertir,netoCredito:()=>of({total:1180,neto:1180,comprobante:'Factura',ambienteEmision:'BETA'})}},
    ]});
    const f=TestBed.createComponent(ProformaListComponent);await f.whenStable();
    const pagina=f.componentInstance;
    pagina.abrirConversion({id:7,clienteNombre:'Cliente',moneda:'SOLES',estado:'ACEPTADA',total:1180,fechaEmision:pagina.hoy,
      cotizacion:{clasificacionDetraccion:'NO_SUJETO'},
      items:[{productoNombre:'Servicio',cantidad:1,precioUnitario:1000,descuentoPorcentaje:0,subtotalItem:1000}]});
    await f.whenStable();pagina.confirmarConversion();await f.whenStable();
    expect(convertir).not.toHaveBeenCalled();
    expect(pagina.revisionEmision()).toMatchObject({cliente:'Cliente',total:1180,ambiente:'BETA',comprobante:'Factura'});
    pagina.cerrarRevision();expect(convertir).not.toHaveBeenCalled();
    pagina.confirmarConversion();await f.whenStable();pagina.confirmarEmision();pagina.confirmarEmision();
    expect(convertir).toHaveBeenCalledOnce();
    expect(convertir.mock.calls[0][0]).toBe(7);
    expect(convertir.mock.calls[0][8]).toBe('BETA');
    f.destroy();
  });
});
