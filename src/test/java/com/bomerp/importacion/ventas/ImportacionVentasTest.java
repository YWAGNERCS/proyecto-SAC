package com.bomerp.importacion.ventas;

import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.catalogo.producto.repository.ProductoRepository;
import com.bomerp.clientes.cliente.repository.ClienteRepository;
import com.bomerp.cobranza.cobro.service.CobranzaService;
import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.facturacion.comprobante.repository.ComprobanteRepository;
import com.bomerp.facturacion.facturacion.service.EnvioSunatService;
import com.bomerp.facturacion.facturacion.service.FacturacionService;
import com.bomerp.facturacion.ose.integration.OseClient;
import com.bomerp.seguridad.permisos.KeycloakAdminClient;
import com.bomerp.ventas.venta.repository.VentaRepository;
import com.bomerp.ventas.venta.service.VentaService;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties={
    "spring.datasource.url=jdbc:h2:mem:ventas-importadas;MODE=Oracle;DB_CLOSE_DELAY=-1", "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:1/keys",
    "app.facturacion.modo=simulado", "app.empresa.ruc=20521632268", "spring.mail.username=", "app.notificaciones.correo-oficina="
})
@AutoConfigureMockMvc
class ImportacionVentasTest {
    @Autowired ImportacionVentasService servicio;@Autowired ProductoRepository productos;@Autowired ClienteRepository clientes;
    @Autowired VentaRepository ventas;@Autowired ComprobanteRepository comprobantes;@Autowired CobranzaService cobranza;
    @Autowired VentaService ventaService;@Autowired EnvioSunatService envios;@Autowired FacturacionService facturacion;@Autowired MockMvc http;
    @Autowired com.bomerp.catalogo.importacion.ImportacionCatalogoService catalogoImportacion;
    @MockitoBean KeycloakAdminClient keycloak;@MockitoBean OseClient ose;
    static AtomicInteger numeros=new AtomicInteger(5000);
    String numero(){return "%08d".formatted(numeros.incrementAndGet());}
    String ruc(){return "20%09d".formatted(numeros.incrementAndGet());}
    @Test void cargaCompletaDeCatalogoVentasYPagosConservaSaldosPorMonedaYConstanciasPendientes() throws Exception {
        String[] nombres={"Equipo de aire acondicionado de ejemplo","Accesorios de ejemplo","Informe técnico de ingeniería de ejemplo","Equipo de refrigeración de ejemplo"};
        String[] tipos={"EQUIPO","MATERIAL","SERVICIO","EQUIPO"};
        String grupo="Importación integral "+UUID.randomUUID();
        MockMultipartFile catalogo;
        try(var wb=new XSSFWorkbook(new ByteArrayInputStream(catalogoImportacion.plantilla()));var out=new ByteArrayOutputStream()) {
            for(int i=0;i<nombres.length;i++) {
                var row=wb.getSheet("Catalogo").createRow(i+1);
                Object[] datos={nombres[i],grupo,tipos[i],grupo,i==3?"USD":"PEN",i==0?1500:i==1?500:i==2?1000:500,100};
                for(int j=0;j<datos.length;j++){var cell=row.createCell(j);if(datos[j] instanceof Number n)cell.setCellValue(n.doubleValue());else cell.setCellValue(datos[j].toString());}
            }
            wb.write(out);catalogo=new MockMultipartFile("archivo","catalogo.xlsx","",out.toByteArray());
        }
        long productosAntes=productos.count();
        var catalogoRevisado=catalogoImportacion.revisar(catalogo);
        assertThat(catalogoRevisado.valida()).isTrue();assertThat(productos.count()).isEqualTo(productosAntes);
        assertThat(catalogoImportacion.confirmar(catalogo,catalogoRevisado.huella()).creados()).isEqualTo(4);
        var material=productos.findAll().stream().filter(p->p.getNombre().equals(nombres[1])).findFirst().orElseThrow();
        assertThat(material.getStockActual()).isZero();
        MockMultipartFile archivo;
        try(var recurso=getClass().getResourceAsStream("/importacion/ventas-ejemplo-iso.xlsx")) {
            archivo=new MockMultipartFile("archivos","ventas.xlsx","",recurso.readAllBytes());
        }
        long ventasAntes=ventas.count(),clientesAntes=clientes.count();
        var revision=servicio.revisar(new MockMultipartFile[]{archivo},List.of());
        assertThat(revision.valida()).as("errores de las ventas: %s",revision.documentos()).isTrue();
        assertThat(revision.documentos()).hasSize(3);assertThat(ventas.count()).isEqualTo(ventasAntes);assertThat(clientes.count()).isEqualTo(clientesAntes);
        var resultado=servicio.confirmar(new MockMultipartFile[]{archivo},List.of(),revision.huella(),"lucy","prueba-integral");
        assertThat(resultado.ventas()).isEqualTo(3);assertThat(ventas.count()).isEqualTo(ventasAntes+3);assertThat(clientes.count()).isEqualTo(clientesAntes+3);
        var saldos=cobranza.porCobrar(null);
        var uno=saldos.stream().filter(s->s.ventaId().equals(resultado.ids().get(0))).findFirst().orElseThrow();
        assertThat(uno.netoPorCobrar()).isEqualByComparingTo("1360");assertThat(uno.saldo()).isEqualByComparingTo("1360");
        assertThat(cobranza.historial(null,uno.ventaId())).hasSize(2);
        assertThat(cobranza.historial(null,uno.ventaId()).stream().map(p->p.fecha())).containsExactlyInAnyOrder(LocalDate.of(2026,11,15),LocalDate.of(2026,11,20));
        var dos=saldos.stream().filter(s->s.ventaId().equals(resultado.ids().get(1))).findFirst().orElseThrow();
        assertThat(dos.netoPorCobrar()).isZero();assertThat(dos.deduccionPendiente()).isEqualByComparingTo("141.60");assertThat(dos.saldo()).isEqualByComparingTo("141.60");
        assertThat(cobranza.pagadoDeVenta(dos.ventaId()).pagado()).isEqualByComparingTo("1038.40");
        var tres=saldos.stream().filter(s->s.ventaId().equals(resultado.ids().get(2))).findFirst().orElseThrow();
        assertThat(tres.saldo()).isEqualByComparingTo("590");assertThat(cobranza.historial(null,tres.ventaId())).isEmpty();
        var dolar=ventaService.obtenerPorIdPublico(tres.ventaId());assertThat(dolar.getMoneda().name()).isEqualTo("DOLARES");assertThat(dolar.getTipoCambio()).isEqualByComparingTo("3.8");
        assertThat(productos.findById(material.getId()).orElseThrow().getStockActual()).isZero();
        assertThat(ventas.lineasDeVentas(resultado.ids())).allSatisfy(l->assertThat(l.getCostoUnitario()).isNull());
        for(Long id:resultado.ids())assertThat(comprobantes.findByVentaIdAndReemplazadoFalse(id).orElseThrow().esImportado()).isTrue();
        verify(ose,never()).emitir(any(Comprobante.class));
        var duplicados=servicio.revisar(new MockMultipartFile[]{archivo},List.of());assertThat(duplicados.valida()).isFalse();
        assertThatThrownBy(()->servicio.confirmar(new MockMultipartFile[]{archivo},List.of(),duplicados.huella(),"lucy","prueba-integral")).hasMessageContaining("ya registrados");
        assertThat(ventas.count()).isEqualTo(ventasAntes+3);assertThat(clientes.count()).isEqualTo(clientesAntes+3);
    }
    Producto producto(){Producto p=new Producto();p.setNombre("Producto anterior "+UUID.randomUUID());p.setTipoProducto(Producto.TipoProducto.MATERIAL);p.setSector(Producto.Sector.MATERIAL_SERVICIO);p.setCostoBase(new BigDecimal("60"));p.setMargenPorcentaje(new BigDecimal("50"));p.setMoneda(Producto.Moneda.SOLES);p.setStockActual(10);p.setStockMinimo(0);return productos.saveAndFlush(p);}
    Object[] fila(Producto p,String numero,String doc){return new Object[]{"FACTURA","F099",numero,"2024-01-10",doc,"Cliente histórico","PEN",1,p.getNombre(),1,100,0,118,"2024-02-10",70,"2024-01-20","TRANSFERENCIA","NINGUNA",0,0,null,null};}
    MockMultipartFile excel(Object[]... filas)throws Exception{
        try(var wb=new XSSFWorkbook();var out=new ByteArrayOutputStream()){
            var hoja=wb.createSheet("Ventas");var encabezado=hoja.createRow(0);for(int c=0;c<LectorVentasAnteriores.COLUMNAS.length;c++)encabezado.createCell(c).setCellValue(LectorVentasAnteriores.COLUMNAS[c]);for(int r=0;r<filas.length;r++){var row=hoja.createRow(r+1);for(int c=0;c<filas[r].length;c++){Object v=filas[r][c];if(v==null)continue;var cell=row.createCell(c);if(v instanceof Number n)cell.setCellValue(n.doubleValue());else cell.setCellValue(v.toString());}}wb.write(out);return new MockMultipartFile("archivos","ventas.xlsx","application/octet-stream",out.toByteArray());
        }
    }
    MockMultipartFile xml(Producto p,String num,String doc,String moneda,String extra){
        String contenido="""
            <Invoice xmlns="urn:oasis:names:specification:ubl:schema:xsd:Invoice-2" xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2" xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2">
            <cbc:UBLVersionID>2.1</cbc:UBLVersionID><cbc:ID>F099-%s</cbc:ID><cbc:IssueDate>2024-01-10</cbc:IssueDate><cbc:InvoiceTypeCode>01</cbc:InvoiceTypeCode><cbc:DocumentCurrencyCode>%s</cbc:DocumentCurrencyCode>
            <cac:AccountingSupplierParty><cac:Party><cac:PartyIdentification><cbc:ID>20521632268</cbc:ID></cac:PartyIdentification></cac:Party></cac:AccountingSupplierParty>
            <cac:AccountingCustomerParty><cac:Party><cac:PartyIdentification><cbc:ID>%s</cbc:ID></cac:PartyIdentification><cac:PartyLegalEntity><cbc:RegistrationName>Cliente histórico</cbc:RegistrationName></cac:PartyLegalEntity></cac:Party></cac:AccountingCustomerParty>
            %s
            <cac:TaxTotal><cbc:TaxAmount currencyID="%s">18.00</cbc:TaxAmount><cac:TaxSubtotal><cbc:TaxableAmount currencyID="%s">100.00</cbc:TaxableAmount><cbc:TaxAmount currencyID="%s">18.00</cbc:TaxAmount><cac:TaxCategory><cac:TaxScheme><cbc:ID>1000</cbc:ID></cac:TaxScheme></cac:TaxCategory></cac:TaxSubtotal></cac:TaxTotal>
            <cac:LegalMonetaryTotal><cbc:LineExtensionAmount currencyID="%s">100.00</cbc:LineExtensionAmount><cbc:PayableAmount currencyID="%s">118.00</cbc:PayableAmount></cac:LegalMonetaryTotal>
            <cac:InvoiceLine><cbc:InvoicedQuantity>1</cbc:InvoicedQuantity><cbc:LineExtensionAmount currencyID="%s">100.00</cbc:LineExtensionAmount><cac:TaxTotal><cac:TaxSubtotal><cac:TaxCategory><cbc:Percent>18</cbc:Percent><cbc:TaxExemptionReasonCode>10</cbc:TaxExemptionReasonCode></cac:TaxCategory></cac:TaxSubtotal></cac:TaxTotal><cac:Item><cbc:Description>%s</cbc:Description></cac:Item><cac:Price><cbc:PriceAmount currencyID="%s">100.00</cbc:PriceAmount></cac:Price></cac:InvoiceLine></Invoice>
            """.formatted(num,moneda,doc,extra,moneda,moneda,moneda,moneda,moneda,moneda,p.getNombre(),moneda);
        return new MockMultipartFile("archivos","factura.xml","application/xml",contenido.getBytes(StandardCharsets.UTF_8));
    }
    ImportacionVentasService.Ajuste ajuste(String n,Long p,BigDecimal tc,BigDecimal pago){return new ImportacionVentasService.Ajuste("F099-"+n,List.of(p),tc,pago,pago.signum()>0?LocalDate.of(2024,1,20):null,pago.signum()>0?"TRANSFERENCIA":null,LocalDate.of(2024,2,10));}
    @Test void revisarNoGuardaNadaYConfirmarRespetaSaldoFechaKardexYCostoDesconocido()throws Exception{
        Producto p=producto();String n=numero();String doc=ruc();var archivo=excel(fila(p,n,doc));long antes=ventas.count(),clientesAntes=clientes.count();
        var r=servicio.revisar(new MockMultipartFile[]{archivo},List.of());assertThat(r.valida()).isTrue();assertThat(r.documentos().getFirst().clienteNuevo()).isTrue();
        assertThat(ventas.count()).isEqualTo(antes);assertThat(clientes.count()).isEqualTo(clientesAntes);
        Long id=servicio.confirmar(new MockMultipartFile[]{archivo},List.of(),r.huella(),"lucy","usuario-importador").ids().getFirst();
        var venta=ventaService.obtenerPorIdPublico(id);assertThat(venta.getFechaVenta()).isEqualTo(LocalDate.of(2024,1,10));assertThat(venta.calcularTotal()).isEqualByComparingTo("118");
        var saldo=cobranza.porCobrar(venta.getCliente().getId()).stream().filter(x->x.ventaId().equals(id)).findFirst().orElseThrow();assertThat(saldo.saldo()).isEqualByComparingTo("48");
        assertThat(cobranza.historial(null,id).getFirst().fecha()).isEqualTo(LocalDate.of(2024,1,20));
        assertThat(productos.findById(p.getId()).orElseThrow().getStockActual()).isEqualTo(10);assertThat(ventas.detallesDeProducto(p.getId())).isEmpty();
        assertThat(ventas.lineasDeVentas(List.of(id)).getFirst().getCostoUnitario()).isNull();
        Comprobante c=comprobantes.findByVentaIdAndReemplazadoFalse(id).orElseThrow();assertThat(c.esImportado()).isTrue();assertThat(c.estadoParaMostrar()).isEqualTo("IMPORTADO");assertThat(c.getEnvio().getCodigo()).isNull();
        assertThat(comprobantes.pendientesParaReintentar(Comprobante.EstadoSunat.PENDIENTE,20,1033,LocalDate.of(2000,1,1),org.springframework.data.domain.Limit.of(100))).noneMatch(x->x.getId().equals(c.getId()));
        assertThatThrownBy(()->ventaService.anular(id,"Prueba de anulación","lucy")).hasMessageContaining("importada");
        envios.enviarComprobante(c.getId());assertThatThrownBy(()->envios.reenviarComprobante(c.getId())).hasMessageContaining("importado");
        assertThatThrownBy(()->facturacion.emitirComprobanteParaVenta(id)).hasMessageContaining("importada");
        verify(ose,never()).emitir(any(Comprobante.class));
    }
    @Test void xmlRequierePagoExplicitoYCambioOriginalEnUsdYConservaArchivo()throws Exception{
        var p=producto();String n=numero();var a=xml(p,n,ruc(),"USD","");
        var inicial=servicio.revisar(new MockMultipartFile[]{a},List.of());assertThat(inicial.valida()).isFalse();assertThat(inicial.documentos().getFirst().errores()).anyMatch(e->e.contains("tipo de cambio"));
        var opts=List.of(ajuste(n,p.getId(),new BigDecimal("3.80"),BigDecimal.ZERO));var r=servicio.revisar(new MockMultipartFile[]{a},opts);assertThat(r.valida()).isTrue();
        Long id=servicio.confirmar(new MockMultipartFile[]{a},opts,r.huella(),"lucy","usuario").ids().getFirst();var v=ventaService.obtenerPorIdPublico(id);
        assertThat(v.getTipoCambio()).isEqualByComparingTo("3.8");assertThat(v.calcularTotal()).isEqualByComparingTo("118");assertThat(cobranza.pagadoDeVenta(id).pagado()).isZero();
        assertThat(comprobantes.findByVentaIdAndReemplazadoFalse(id).orElseThrow().getEnvio().getXmlFirmado()).isEqualTo(a.getBytes());
    }
    @Test void xmlLuegoExcelNoDuplicaElMismoComprobante()throws Exception{
        var p=producto();String n=numero(),doc=ruc();var a=xml(p,n,doc,"PEN","");var opts=List.of(ajuste(n,p.getId(),null,BigDecimal.ZERO));
        var r=servicio.revisar(new MockMultipartFile[]{a},opts);servicio.confirmar(new MockMultipartFile[]{a},opts,r.huella(),"lucy","usuario");
        var x=excel(fila(p,n,doc));long cantidad=ventas.count();var repetida=servicio.revisar(new MockMultipartFile[]{x},List.of());assertThat(repetida.valida()).isFalse();
        assertThatThrownBy(()->servicio.confirmar(new MockMultipartFile[]{x},List.of(),repetida.huella(),"lucy","usuario")).hasMessageContaining("ya registrados");assertThat(ventas.count()).isEqualTo(cantidad);
    }
    @Test void unaFilaInvalidaImpideTodaLaCarga()throws Exception{
        var p=producto();Object[] mala=fila(p,numero(),ruc());mala[12]=119;var a=excel(fila(p,numero(),ruc()),mala);long antes=ventas.count(),clientesAntes=clientes.count();
        var r=servicio.revisar(new MockMultipartFile[]{a},List.of());assertThat(r.valida()).isFalse();
        assertThatThrownBy(()->servicio.confirmar(new MockMultipartFile[]{a},List.of(),r.huella(),"lucy","usuario")).hasMessageContaining("errores");assertThat(ventas.count()).isEqualTo(antes);assertThat(clientes.count()).isEqualTo(clientesAntes);
    }
    @Test void cambioDePagoSinRevisarSeRechaza()throws Exception{
        var p=producto();String n=numero();var a=excel(fila(p,n,ruc()));var r=servicio.revisar(new MockMultipartFile[]{a},List.of());
        assertThatThrownBy(()->servicio.confirmar(new MockMultipartFile[]{a},List.of(ajuste(n,p.getId(),null,new BigDecimal("50"))),r.huella(),"lucy","usuario")).hasMessageContaining("cambiaron");
    }
    @Test void pagoADjNoAcreditaDetraccionNiDaVentaPorPagada()throws Exception{
        var p=producto();String n=numero();var a=xml(p,n,ruc(),"PEN","<cac:PaymentTerms><cbc:ID>Detraccion</cbc:ID><cbc:PaymentMeansID>037</cbc:PaymentMeansID><cbc:PaymentPercent>12</cbc:PaymentPercent><cbc:Amount currencyID=\"PEN\">14.00</cbc:Amount></cac:PaymentTerms>");
        var opts=List.of(ajuste(n,p.getId(),null,new BigDecimal("104")));var r=servicio.revisar(new MockMultipartFile[]{a},opts);assertThat(r.valida()).isTrue();
        Long id=servicio.confirmar(new MockMultipartFile[]{a},opts,r.huella(),"lucy","usuario").ids().getFirst();var v=ventaService.obtenerPorIdPublico(id);
        var saldo=cobranza.porCobrar(v.getCliente().getId()).stream().filter(x->x.ventaId().equals(id)).findFirst().orElseThrow();assertThat(saldo.saldo()).isEqualByComparingTo("14");assertThat(saldo.deduccionPendiente()).isEqualByComparingTo("14");assertThat(saldo.netoPorCobrar()).isZero();
    }
    @Test void productoDesconocidoPuedeAsociarseSinCambiarDescripcionOriginal()throws Exception{
        var p=producto();String n=numero();var f=fila(p,n,ruc());f[8]="Descripción del comprobante antiguo";var a=excel(f);var r=servicio.revisar(new MockMultipartFile[]{a},List.of());assertThat(r.valida()).isFalse();
        var opts=List.of(ajuste(n,p.getId(),null,new BigDecimal("70")));r=servicio.revisar(new MockMultipartFile[]{a},opts);assertThat(r.valida()).isTrue();
        Long id=servicio.confirmar(new MockMultipartFile[]{a},opts,r.huella(),"lucy","usuario").ids().getFirst();assertThat(ventas.lineasDeVentas(List.of(id)).getFirst().getDescripcion()).isEqualTo("Descripción del comprobante antiguo");
    }
    @Test void rechazaXmlDeOtraEmpresaYEntidadesExternas()throws Exception{
        var p=producto();var a=xml(p,numero(),ruc(),"PEN","");String contenido=new String(a.getBytes(),StandardCharsets.UTF_8).replace("20521632268","20111111111");
        var ajeno=new MockMultipartFile("archivos","ajeno.xml","",contenido.getBytes(StandardCharsets.UTF_8));assertThatThrownBy(()->servicio.revisar(new MockMultipartFile[]{ajeno},List.of())).hasMessageContaining("RUC emisor");
        var xxe=new MockMultipartFile("archivos","externo.xml","","<!DOCTYPE Invoice [<!ENTITY x SYSTEM 'file:///no-debe-leerse'>]><Invoice>&x;</Invoice>".getBytes(StandardCharsets.UTF_8));assertThatThrownBy(()->servicio.revisar(new MockMultipartFile[]{xxe},List.of())).hasMessageContaining("seguridad");
    }
    @Test void pagoCompletoRegistraFechaRealYNingunSaldo()throws Exception{
        var p=producto();var fila=fila(p,numero(),ruc());fila[14]=118;var a=excel(fila);var r=servicio.revisar(new MockMultipartFile[]{a},List.of());Long id=servicio.confirmar(new MockMultipartFile[]{a},List.of(),r.huella(),"lucy","usuario").ids().getFirst();
        assertThat(ventaService.obtenerPorIdPublico(id).getEstadoPago().name()).isEqualTo("PAGADO");assertThat(cobranza.pagadoDeVenta(id).pagado()).isEqualByComparingTo("118");
    }
    @Test void confirmacionesSimultaneasNoDuplicanVentaNiCliente()throws Exception{
        var p=producto();String n=numero(),doc=ruc();var a=excel(fila(p,n,doc));var r=servicio.revisar(new MockMultipartFile[]{a},List.of());var barrera=new CyclicBarrier(2);
        try(var pool=Executors.newFixedThreadPool(2)){Callable<Boolean> intento=()->{barrera.await(10,TimeUnit.SECONDS);try{servicio.confirmar(new MockMultipartFile[]{a},List.of(),r.huella(),"lucy","usuario");return true;}catch(RuntimeException e){return false;}};var x=pool.submit(intento);var y=pool.submit(intento);assertThat((x.get(30,TimeUnit.SECONDS)?1:0)+(y.get(30,TimeUnit.SECONDS)?1:0)).isEqualTo(1);}
        assertThat(clientes.findAll().stream().filter(c->doc.equals(c.getRuc())).count()).isEqualTo(1);assertThat(comprobantes.findAll().stream().filter(c->n.equals(c.getNumero())).count()).isEqualTo(1);
    }
    @Test void permisoImportarSeExigeTambienEnLaApi()throws Exception{
        http.perform(get("/api/v1/admin/ventas/importacion/plantilla").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ASISTENTE")))) .andExpect(status().isForbidden());
        http.perform(get("/api/v1/admin/ventas/importacion/plantilla").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ASISTENTE"),new SimpleGrantedAuthority("ROLE_PERM_IMPORTAR_VENTAS")))) .andExpect(status().isOk());
        http.perform(multipart("/api/v1/admin/ventas/importacion/confirmar").file(excel(fila(producto(),numero(),ruc()))).param("opciones","[]").param("huella","otra").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ASISTENTE")))) .andExpect(status().isForbidden());
    }
    @Test void cuotasHistoricasConservanElPrimerVencimientoPendiente() throws Exception {
        var p=producto();String n=numero();String terms="""
            <cac:PaymentTerms><cbc:ID>FormaPago</cbc:ID><cbc:PaymentMeansID>Credito</cbc:PaymentMeansID><cbc:Amount currencyID="PEN">118.00</cbc:Amount></cac:PaymentTerms>
            <cac:PaymentTerms><cbc:ID>FormaPago</cbc:ID><cbc:PaymentMeansID>Cuota001</cbc:PaymentMeansID><cbc:Amount currencyID="PEN">50.00</cbc:Amount><cbc:PaymentDueDate>2024-01-15</cbc:PaymentDueDate></cac:PaymentTerms>
            <cac:PaymentTerms><cbc:ID>FormaPago</cbc:ID><cbc:PaymentMeansID>Cuota002</cbc:PaymentMeansID><cbc:Amount currencyID="PEN">68.00</cbc:Amount><cbc:PaymentDueDate>2024-02-10</cbc:PaymentDueDate></cac:PaymentTerms>
            """;
        var a=xml(p,n,ruc(),"PEN",terms);var opts=List.of(ajuste(n,p.getId(),null,new BigDecimal("20")));
        var r=servicio.revisar(new MockMultipartFile[]{a},opts);assertThat(r.valida()).isTrue();assertThat(r.documentos().getFirst().cuotas()).hasSize(2);
        Long id=servicio.confirmar(new MockMultipartFile[]{a},opts,r.huella(),"lucy","usuario").ids().getFirst();
        var saldo=cobranza.porCobrar(null).stream().filter(x->x.ventaId().equals(id)).findFirst().orElseThrow();
        assertThat(saldo.fechaLimitePago()).isEqualTo(LocalDate.of(2024,1,15));assertThat(saldo.cuotas()).hasSize(2);assertThat(saldo.saldo()).isEqualByComparingTo("98");
    }
    @Test void boletaConDniConservaTipoYNoRequiereFacturaNueva() throws Exception {
        var p=producto();String n=numero();var original=xml(p,n,"12345678","PEN","");
        String text=new String(original.getBytes(),StandardCharsets.UTF_8).replace("F099-","B099-").replace("<cbc:InvoiceTypeCode>01</cbc:InvoiceTypeCode>","<cbc:InvoiceTypeCode>03</cbc:InvoiceTypeCode>");
        var a=new MockMultipartFile("archivos","boleta.xml","",text.getBytes(StandardCharsets.UTF_8));
        var opts=List.of(new ImportacionVentasService.Ajuste("B099-"+n,List.of(p.getId()),null,BigDecimal.ZERO,null,null,LocalDate.of(2024,2,10)));
        var r=servicio.revisar(new MockMultipartFile[]{a},opts);assertThat(r.valida()).isTrue();Long id=servicio.confirmar(new MockMultipartFile[]{a},opts,r.huella(),"lucy","usuario").ids().getFirst();
        assertThat(comprobantes.findByVentaIdAndReemplazadoFalse(id).orElseThrow().getTipo()).isEqualTo(Comprobante.TipoComprobante.BOLETA);
    }

    MockMultipartFile separado(Object[] venta,Object[][] detalle,Object[][] pagos) throws Exception {
        try(var wb=new XSSFWorkbook(new ByteArrayInputStream(servicio.plantilla()));var out=new ByteArrayOutputStream()) {
            escribir(wb,"1 Ventas",7,venta);
            for(int i=0;i<detalle.length;i++)escribir(wb,"2 Productos",7+i,detalle[i]);
            for(int i=0;i<pagos.length;i++)escribir(wb,"3 Pagos",7+i,pagos[i]);
            wb.write(out);return new MockMultipartFile("archivos","ventas-simples.xlsx","",out.toByteArray());
        }
    }
    void escribir(XSSFWorkbook wb,String hoja,int fila,Object[] valores) {
        var sheet=wb.getSheet(hoja);var row=sheet.getRow(fila);if(row==null)row=sheet.createRow(fila);
        for(int c=0;c<valores.length;c++){var valor=valores[c];if(valor==null)continue;var cell=row.getCell(c+1);if(cell==null)cell=row.createCell(c+1);if(valor instanceof Number n)cell.setCellValue(n.doubleValue());else cell.setCellValue(valor.toString());}
    }
    @Test void plantillaPorPasosAceptaFechasLocalesYNoImportaElEjemplo() throws Exception {
        var p=producto();String k="F099-"+numero();long antes=ventas.count();
        var a=separado(new Object[]{k,"10/01/2024",ruc(),"Cliente histórico","Soles",118,"10/02/2024",null},
            new Object[][]{{k,p.getNombre(),1,100,null}},new Object[][]{});
        var r=servicio.revisar(new MockMultipartFile[]{a},List.of());assertThat(r.valida()).isTrue();assertThat(r.documentos()).hasSize(1);
        assertThat(r.documentos().getFirst().cobradoJD()).isZero();assertThat(r.documentos().getFirst().fecha()).isEqualTo(LocalDate.of(2024,1,10));
        assertThat(ventas.count()).isEqualTo(antes);
        Long id=servicio.confirmar(new MockMultipartFile[]{a},List.of(),r.huella(),"lucy","usuario").ids().getFirst();
        assertThat(cobranza.pagadoDeVenta(id).pagado()).isZero();assertThat(ventas.count()).isEqualTo(antes+1);
    }
    @Test void variosPagosSeConservanConSusFechasSinAgruparlosEnUnSoloMovimiento() throws Exception {
        var p=producto();String n=numero(),k="F099-"+n;
        var a=separado(new Object[]{k,"2024-01-10",ruc(),"Cliente histórico","Dólares",118,"2024-02-10",3.8},
            new Object[][]{{k,p.getNombre(),1,100,0}},new Object[][]{{k,"20/01/2024",20,"Transferencia"},{k,"25/01/2024",30,"Depósito"}});
        var r=servicio.revisar(new MockMultipartFile[]{a},List.of());assertThat(r.valida()).isTrue();assertThat(r.documentos().getFirst().pagos()).hasSize(2);
        assertThat(r.documentos().getFirst().cobradoJD()).isEqualByComparingTo("50");
        var opts=List.of(new ImportacionVentasService.Ajuste(k,List.of(p.getId()),new BigDecimal("3.8"),new BigDecimal("50"),null,null,LocalDate.of(2024,2,10)));
        r=servicio.revisar(new MockMultipartFile[]{a},opts);assertThat(r.valida()).isTrue();
        Long id=servicio.confirmar(new MockMultipartFile[]{a},opts,r.huella(),"lucy","usuario").ids().getFirst();
        assertThat(cobranza.historial(null,id)).hasSize(2);assertThat(cobranza.historial(null,id).stream().map(c->c.fecha())).containsExactlyInAnyOrder(LocalDate.of(2024,1,20),LocalDate.of(2024,1,25));
        assertThat(cobranza.pagadoDeVenta(id).pagado()).isEqualByComparingTo("50");assertThat(ventaService.obtenerPorIdPublico(id).getTipoCambio()).isEqualByComparingTo("3.8");
        var cambiados=List.of(ajuste(n,p.getId(),new BigDecimal("3.8"),new BigDecimal("70")));
        assertThat(servicio.revisar(new MockMultipartFile[]{a},cambiados).valida()).isFalse();
    }
    @Test void hojaDePagosNoPuedeReferirseAOtroComprobante() throws Exception {
        var p=producto();String k="F099-"+numero();
        var a=separado(new Object[]{k,"2024-01-10",ruc(),"Cliente histórico","Soles",118,"2024-02-10",null},
            new Object[][]{{k,p.getNombre(),1,100,0}},new Object[][]{{"F099-99999999","2024-01-20",10,"Efectivo"}});
        assertThatThrownBy(()->servicio.revisar(new MockMultipartFile[]{a},List.of())).hasMessageContaining("3 Pagos, fila 8").hasMessageContaining("1 Ventas");
    }
    @Test void ejemploDeLaGuiaNoSeCargaAlSubirPlantillaVacia() throws Exception {
        long antes=ventas.count();var a=new MockMultipartFile("archivos","plantilla.xlsx","",servicio.plantilla());
        assertThatThrownBy(()->servicio.revisar(new MockMultipartFile[]{a},List.of())).hasMessageContaining("1 Ventas");assertThat(ventas.count()).isEqualTo(antes);
    }
    @Test void descuentoEscritoComoPorcentajeSeInterpretaComoEnExcel() throws Exception {
        var p=producto();String k="F099-"+numero();
        var a=separado(new Object[]{k,"2024-01-10",ruc(),"Cliente histórico","Soles",106.20,"2024-02-10",null},
            new Object[][]{{k,p.getNombre(),1,100,"10%"}},new Object[][]{});
        var r=servicio.revisar(new MockMultipartFile[]{a},List.of());assertThat(r.valida()).isTrue();assertThat(r.documentos().getFirst().base()).isEqualByComparingTo("90");
    }
}
