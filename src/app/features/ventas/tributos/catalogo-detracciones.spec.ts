import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { CatalogoDetraccionesComponent } from './catalogo-detracciones';
import { FichaDetraccion, TasasDetraccionService } from '../../../core/services/tasas-detraccion-service';

const fichas:FichaDetraccion[]=[
  {codigo:'030',nombre:'Contratos de construcción',tasaLegal:'4 %',grupo:'Servicios · Anexo 3',regla:'Total mayor a S/ 700.',fuente:'https://orientacion.sunat.gob.pe/apendices-del-sistema-de-detracciones',clasificacion:'CONSTRUCCION',habilitado:true,habitualJD:true,pendiente:''},
  {codigo:'027',nombre:'Transporte de bienes por vía terrestre',tasaLegal:'4 %',grupo:'Transporte de carga',regla:'Importe o valor referencial mayor a S/ 400.',fuente:'https://orientacion.sunat.gob.pe/detracciones-en-el-transporte-de-bienes-por-via-terrestre',clasificacion:null,habilitado:false,habitualJD:false,pendiente:'Solo consulta: faltan datos del transporte.'},
];
describe('Consulta de códigos SUNAT',()=>{
  it('busca sin tildes y diferencia consulta de emisión, sin botón para aplicar un régimen no soportado',async()=>{
    TestBed.configureTestingModule({providers:[{provide:TasasDetraccionService,useValue:{catalogo:()=>of(fichas)}}]});
    const f=TestBed.createComponent(CatalogoDetraccionesComponent);await f.whenStable();
    expect(f.nativeElement.querySelectorAll('article').length).toBe(2);
    const buscar=f.nativeElement.querySelector('input') as HTMLInputElement;
    buscar.value='via terrestre';buscar.dispatchEvent(new Event('input'));await f.whenStable();
    expect(f.nativeElement.querySelectorAll('article').length).toBe(1);
    expect(f.nativeElement.textContent).toContain('valor referencial');
    expect(f.nativeElement.textContent).toContain('Solo consulta');
    expect(f.nativeElement.querySelector('article button')).toBeNull();
    expect(f.nativeElement.querySelector('article a').href).toBe(fichas[1].fuente);
    buscar.value='030';buscar.dispatchEvent(new Event('input'));await f.whenStable();
    expect(f.nativeElement.textContent).toContain('Habitual de JD');
    expect(f.nativeElement.textContent).not.toContain('faltan datos del transporte');
  });
  it('permite reintentar si falla la consulta',async()=>{
    const catalogo=vi.fn().mockReturnValueOnce(throwError(()=>new Error('sin conexión'))).mockReturnValue(of(fichas));
    TestBed.configureTestingModule({providers:[{provide:TasasDetraccionService,useValue:{catalogo}}]});
    const f=TestBed.createComponent(CatalogoDetraccionesComponent);await f.whenStable();
    expect(f.nativeElement.querySelector('[role=alert]')).not.toBeNull();
    (f.nativeElement.querySelector('button') as HTMLButtonElement).click();await f.whenStable();
    expect(f.nativeElement.querySelector('[role=alert]')).toBeNull();
    expect(f.nativeElement.querySelectorAll('article').length).toBe(2);
  });
});
