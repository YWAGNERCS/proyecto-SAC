import { estadoCorreo } from './estado-correo';
describe('Seguimiento visible del correo de cotizaciones',()=>{
 it('marca por enviar si no existe registro',()=>expect(estadoCorreo({enviadoCorreo:false}).texto).toBe('Por enviar'));
 it('reconoce envíos antiguos sin inventar una fecha',()=>expect(estadoCorreo({enviadoCorreo:true}).texto).toBe('Enviado'));
 it('distingue envío con PDF de lectura',()=>expect(estadoCorreo({ultimoEstadoCorreo:'ENVIADO'}).detalle).toContain('No confirma'));
 it('advierte cuando el correo salió sin PDF',()=>expect(estadoCorreo({ultimoEstadoCorreo:'ENVIADO_SIN_PDF'}).texto).toBe('Enviado sin PDF'));
 it('muestra el fallo del primer envío',()=>expect(estadoCorreo({enviadoCorreo:false,ultimoEstadoCorreo:'FALLO'}).texto).toBe('No enviado: error'));
 it('conserva la existencia de un envío anterior si falla el reenvío',()=>expect(estadoCorreo({enviadoCorreo:true,ultimoEstadoCorreo:'FALLO'}).texto).toContain('reenvío fallido'));
 it('explica que falta el correo del cliente',()=>expect(estadoCorreo({ultimoEstadoCorreo:'SIN_CORREO'}).texto).toContain('Sin correo'));
 it('muestra el intento en curso',()=>expect(estadoCorreo({},true).texto).toBe('Enviando…'));
});
