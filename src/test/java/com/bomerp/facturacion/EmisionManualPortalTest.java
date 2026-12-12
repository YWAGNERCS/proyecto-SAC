package com.bomerp.facturacion;

import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.catalogo.producto.repository.ProductoRepository;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.clientes.cliente.repository.ClienteRepository;
import com.bomerp.facturacion.facturacion.service.*;
import com.bomerp.facturacion.ose.integration.OseClient;
import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.facturacion.comprobante.repository.ComprobanteRepository;
import com.bomerp.importacion.ventas.VinculacionPortalController;
import com.bomerp.ventas.venta.service.VentaService;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.venta.repository.VentaRepository;
import com.bomerp.cobranza.cobro.service.CobranzaService;
import com.bomerp.seguridad.permisos.KeycloakAdminClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.mock.web.MockMultipartFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:emision-manual;MODE=Oracle;DB_CLOSE_DELAY=-1","spring.datasource.username=sa","spring.datasource.password=","spring.jpa.hibernate.ddl-auto=create-drop","spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:1/keys","app.facturacion.modo=simulado","app.empresa.ruc=20521632268","spring.mail.username=","app.notificaciones.correo-oficina="})
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
class EmisionManualPortalTest {
    @Autowired VentaService ventas;@Autowired VentaRepository repo;@Autowired ProductoRepository productos;@Autowired ClienteRepository clientes;
    @Autowired ComprobanteRepository comprobantes;@Autowired FacturacionService facturacion;@Autowired EmisionManualService manual;
    @Autowired VinculacionPortalController portal;@Autowired CobranzaService cobros;
    @MockitoBean OseClient ose;@MockitoBean KeycloakAdminClient keycloak;
    @Autowired org.springframework.test.web.servlet.MockMvc http;
    @Autowired org.springframework.transaction.PlatformTransactionManager transacciones;
    @BeforeEach void preparar(){when(ose.ambiente()).thenReturn(Comprobante.AmbienteEmision.SIMULADO);}
    Long venta(){return venta(1);}
    Long venta(int cantidad){
        Cliente c=new Cliente();c.setNombreORazonSocial("Cliente "+UUID.randomUUID());c.setTipo(Cliente.TipoCliente.EMPRESA);c.setRuc("20987654321");c.setDireccion("Dirección original");c=clientes.saveAndFlush(c);
        Producto p=new Producto();p.setNombre("Material "+UUID.randomUUID());p.setSector(Producto.Sector.MATERIAL_SERVICIO);p.setTipoProducto(Producto.TipoProducto.MATERIAL);p.setMoneda(Producto.Moneda.SOLES);p.setCostoBase(new BigDecimal("100"));p.setMargenPorcentaje(BigDecimal.ZERO);p.setStockActual(10);p.setStockMinimo(0);p=productos.saveAndFlush(p);
        return ventas.registrarVentaDirecta(c.getId(),List.of(new VentaService.ItemVentaDTO(p.getId(),cantidad,BigDecimal.ZERO)),Venta.TipoPago.CONTADO,null,Venta.Moneda.SOLES,new BigDecimal("3.8"),"prueba","prueba",null).id();
    }
    Long creditoConDetraccion(){
        return new org.springframework.transaction.support.TransactionTemplate(transacciones).execute(t->{
            Long id=venta(8);var v=repo.findById(id).orElseThrow();v.setTipoPago(Venta.TipoPago.CREDITO);v.setEstadoPago(Venta.EstadoPago.PENDIENTE);
            v.setTipoDeduccion(Venta.TipoDeduccion.DETRACCION);v.setCodigoDetraccion("030");v.setPorcentajeDeduccion(new BigDecimal("4"));
            v.setMontoDeduccion(new BigDecimal("38"));v.setMontoDetraccionSoles(new BigDecimal("38"));
            v.pactarCuotas(List.of(new com.bomerp.ventas.venta.entity.CuotaCredito(LocalDate.now().plusDays(1),new BigDecimal("302")),
                new com.bomerp.ventas.venta.entity.CuotaCredito(LocalDate.now().plusMonths(1),new BigDecimal("302")),
                new com.bomerp.ventas.venta.entity.CuotaCredito(LocalDate.now().plusMonths(2),new BigDecimal("302"))));
            repo.saveAndFlush(v);return id;
        });
    }
    com.bomerp.cobranza.cobro.dto.CobroResponseDTO pagar(Long id,String importe,com.bomerp.cobranza.cobro.entity.Cobro.MetodoPago metodo){
        var v=ventas.obtenerPorIdPublico(id);
        return cobros.registrar(new com.bomerp.cobranza.cobro.dto.CobroRequestDTO(v.getCliente().getId(),LocalDate.now(),v.getMoneda(),metodo,
            "DEMO-"+UUID.randomUUID(),"Solo prueba",List.of(new com.bomerp.cobranza.cobro.dto.CobroRequestDTO.AbonoDTO(id,new BigDecimal(importe)))),"prueba");
    }
    EmisionManualService.Confirmacion pedido(EmisionManualService.Revision r){return new EmisionManualService.Confirmacion(r.huella(),r.ambiente(),r.cliente()+" corregido","Nueva dirección",r.lineas().stream().map(l->new EmisionManualService.TextoLinea(l.id(),l.descripcion()+" revisado")).toList());}
    MockMultipartFile xml(Long id,String numero){
        var l=ventas.lineasDeVentas(List.of(id)).getFirst();
        String contenido="""
        <Invoice xmlns="urn:oasis:names:specification:ubl:schema:xsd:Invoice-2" xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2" xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2">
        <cbc:UBLVersionID>2.1</cbc:UBLVersionID><cbc:ID>E001-%s</cbc:ID><cbc:IssueDate>%s</cbc:IssueDate><cbc:InvoiceTypeCode>01</cbc:InvoiceTypeCode><cbc:DocumentCurrencyCode>PEN</cbc:DocumentCurrencyCode>
        <cac:AccountingSupplierParty><cac:Party><cac:PartyIdentification><cbc:ID>20521632268</cbc:ID></cac:PartyIdentification></cac:Party></cac:AccountingSupplierParty>
        <cac:AccountingCustomerParty><cac:Party><cac:PartyIdentification><cbc:ID>20987654321</cbc:ID></cac:PartyIdentification><cac:PartyLegalEntity><cbc:RegistrationName>Cliente portal</cbc:RegistrationName></cac:PartyLegalEntity></cac:Party></cac:AccountingCustomerParty>
        <cac:TaxTotal><cbc:TaxAmount currencyID="PEN">18.00</cbc:TaxAmount><cac:TaxSubtotal><cac:TaxCategory><cac:TaxScheme><cbc:ID>1000</cbc:ID></cac:TaxScheme></cac:TaxCategory></cac:TaxSubtotal></cac:TaxTotal>
        <cac:LegalMonetaryTotal><cbc:LineExtensionAmount currencyID="PEN">100.00</cbc:LineExtensionAmount><cbc:PayableAmount currencyID="PEN">118.00</cbc:PayableAmount></cac:LegalMonetaryTotal>
        <cac:InvoiceLine><cbc:InvoicedQuantity>1</cbc:InvoicedQuantity><cbc:LineExtensionAmount currencyID="PEN">100.00</cbc:LineExtensionAmount><cac:TaxTotal><cac:TaxSubtotal><cac:TaxCategory><cbc:Percent>18</cbc:Percent><cbc:TaxExemptionReasonCode>10</cbc:TaxExemptionReasonCode></cac:TaxCategory></cac:TaxSubtotal></cac:TaxTotal><cac:Item><cbc:Description>%s</cbc:Description></cac:Item><cac:Price><cbc:PriceAmount currencyID="PEN">100.00</cbc:PriceAmount></cac:Price></cac:InvoiceLine></Invoice>
        """.formatted(numero,LocalDate.now(),l.getDescripcion());
        return new MockMultipartFile("archivo","comprobante.xml","application/xml",contenido.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    @Test void registrarYRevisarNuncaEmitenNiDescuentanStockDosVeces(){
        long antes=comprobantes.count();Long id=venta();var v=ventas.obtenerPorIdPublico(id);
        assertThat(v.getComprobanteId()).isNull();assertThat(comprobantes.count()).isEqualTo(antes);
        facturacion.emitirVentasPorEmitir();assertThat(comprobantes.count()).isEqualTo(antes);
        var r=manual.revisar(id);assertThat(r.total()).isEqualByComparingTo("118");assertThat(manual.revisar(id).huella()).isEqualTo(r.huella());
        assertThat(productos.findById(ventas.lineasDeVentas(List.of(id)).getFirst().getProducto().getId()).orElseThrow().getStockActual()).isEqualTo(9);
        verify(ose,never()).emitir(any());
    }
    @Test void confirmaEdicionesYUnaSolaEmision(){
        Long id=venta();var r=manual.revisar(id);var c=manual.confirmar(id,pedido(r));
        var guardado=comprobantes.findById(c.id()).orElseThrow();assertThat(guardado.getReceptorNombre()).endsWith("corregido");assertThat(guardado.getReceptorDireccion()).isEqualTo("Nueva dirección");
        assertThat(ventas.lineasDeVentas(List.of(id)).getFirst().getDescripcion()).endsWith("revisado");
        assertThat(guardado.getTotal()).isEqualByComparingTo("118");assertThatThrownBy(()->manual.confirmar(id,pedido(r))).hasMessageContaining("ya tiene comprobante");
    }
    @Test void reservaPortalBloqueaElEnvioYLaLiberacionRequiereDeclaracion(){
        Long id=venta();var r=manual.revisar(id);manual.reservarPortal(id);
        assertThatThrownBy(()->manual.confirmar(id,pedido(r))).hasMessageContaining("cambió");
        assertThatThrownBy(()->facturacion.emitir(id)).hasMessageContaining("portal SUNAT");
        assertThatThrownBy(()->manual.liberarPortal(id,false)).hasMessageContaining("NO emitió");
        assertThat(manual.liberarPortal(id,true).canal()).isNull();
    }
    @Test void xmlVinculadoConservaStockPagosYNoInventaAceptacion()throws Exception{
        Long id=venta();var v=ventas.obtenerPorIdPublico(id);long antes=repo.count();manual.reservarPortal(id);
        var c=portal.vincular(id,xml(id,"80001"));assertThat(c.estadoSunat()).isEqualTo("PORTAL");assertThat(c.sunatCodigo()).isNull();assertThat(c.sunatIntentos()).isZero();
        assertThat(repo.count()).isEqualTo(antes);assertThat(productos.findById(ventas.lineasDeVentas(List.of(id)).getFirst().getProducto().getId()).orElseThrow().getStockActual()).isEqualTo(9);
        assertThat(cobros.historial(null,id)).isEmpty();assertThat(ventas.obtenerPorIdPublico(id).getEstadoPago()).isEqualTo(v.getEstadoPago());
        assertThat(facturacion.estadosDeVentas(List.of(id)).getFirst().comprobante().estado()).isEqualTo("PORTAL");
        assertThatThrownBy(()->portal.vincular(id,xml(id,"80001"))).hasMessageContaining("ya tiene comprobante");
        assertThatThrownBy(()->facturacion.emitir(id)).hasMessageContaining("portal SUNAT");verify(ose,never()).emitir(any());
    }
    @Test void mismoXmlNoSeVinculaAOtraVenta()throws Exception{
        Long uno=venta(),dos=venta();manual.reservarPortal(uno);manual.reservarPortal(dos);portal.vincular(uno,xml(uno,"80002"));
        // Misma serie y número, pero descripción de la segunda venta para superar la validación de líneas.
        assertThatThrownBy(()->portal.vincular(dos,xml(dos,"80002"))).hasMessageContaining("ya está vinculado");
        assertThat(ventas.obtenerPorIdPublico(dos).getComprobanteId()).isNull();
    }
    @Test void rechazaXmlDeOtroEmisorYEntidadesExternasSinModificarLaVenta()throws Exception{
        Long id=venta();manual.reservarPortal(id);var original=xml(id,"80003");
        var ajeno=new MockMultipartFile("archivo","ajeno.xml","",new String(original.getBytes(),java.nio.charset.StandardCharsets.UTF_8).replace("20521632268","20111111111").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThatThrownBy(()->portal.vincular(id,ajeno)).hasMessageContaining("RUC emisor");
        var xxe=new MockMultipartFile("archivo","externo.xml","","<!DOCTYPE Invoice [<!ENTITY x SYSTEM 'file:///no-leer'>]><Invoice>&x;</Invoice>".getBytes());
        assertThatThrownBy(()->portal.vincular(id,xxe)).hasMessageContaining("seguridad");assertThat(ventas.obtenerPorIdPublico(id).getComprobanteId()).isNull();
    }
    @Test void dosConfirmacionesConcurrentesCreanUnSoloComprobante()throws Exception{
        Long id=venta();var r=manual.revisar(id);long antes=comprobantes.count();var barrera=new CyclicBarrier(2);
        try(var pool=Executors.newFixedThreadPool(2)){
            Callable<Boolean> accion=()->{barrera.await(10,TimeUnit.SECONDS);try{manual.confirmar(id,pedido(r));return true;}catch(RuntimeException e){return false;}};
            var a=pool.submit(accion);var b=pool.submit(accion);assertThat((a.get(30,TimeUnit.SECONDS)?1:0)+(b.get(30,TimeUnit.SECONDS)?1:0)).isEqualTo(1);
        }
        assertThat(comprobantes.count()).isEqualTo(antes+1);
    }
    @Test void noEnviaSiCambioLaVentaOElAmbienteDespuesDeRevisar(){
        Long id=venta();var r=manual.revisar(id);var p=pedido(r);
        assertThatThrownBy(()->manual.confirmar(id,new EmisionManualService.Confirmacion(r.huella(),"PRODUCCION",p.cliente(),p.direccion(),p.lineas()))).hasMessageContaining("ambiente");
        var c=ventas.obtenerPorIdPublico(id).getCliente();c.setDireccion("Cambio de otro usuario");clientes.saveAndFlush(c);
        assertThatThrownBy(()->manual.confirmar(id,p)).hasMessageContaining("cambió");assertThat(ventas.obtenerPorIdPublico(id).getComprobanteId()).isNull();
    }
    @Test void rechazaClienteMonedaCantidadesYFormaDePagoDistintos()throws Exception{
        Long id=venta();manual.reservarPortal(id);String original=new String(xml(id,"80004").getBytes(),java.nio.charset.StandardCharsets.UTF_8);
        for(var caso:List.of(
            new String[]{original.replace("20987654321","20987654322"),"receptor"},
            new String[]{original.replace("PEN","USD"),"moneda"},
            new String[]{original.replace("<cbc:InvoicedQuantity>1</cbc:InvoicedQuantity>","<cbc:InvoicedQuantity>2</cbc:InvoicedQuantity>"),"línea 1"},
            new String[]{original.replace("</Invoice>","<cac:PaymentTerms><cbc:ID>FormaPago</cbc:ID><cbc:PaymentMeansID>Credito</cbc:PaymentMeansID><cbc:Amount currencyID=\"PEN\">118.00</cbc:Amount></cac:PaymentTerms></Invoice>"),"crédito"}
        )){
            var archivo=new MockMultipartFile("archivo","portal.xml","",caso[0].getBytes(java.nio.charset.StandardCharsets.UTF_8));
            assertThatThrownBy(()->portal.vincular(id,archivo)).satisfies(e->assertThat(e.getMessage()).containsIgnoringCase(caso[1]));
            assertThat(ventas.obtenerPorIdPublico(id).getComprobanteId()).isNull();
        }
    }
    @Test void apiExigeSesionYNoPermiteEmitirSinRevision()throws Exception{
        Long id=venta();String url="/api/v1/admin/facturacion/emitir/"+id;
        http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
        http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt().authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ASISTENTE"))).contentType("application/json").content("{}"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isConflict());
        assertThat(ventas.obtenerPorIdPublico(id).getComprobanteId()).isNull();
    }
    @Test void unPagoPrevioInvalidaLaRevisionYElDocumentoConservaElSaldoAunquePaguenDespues(){
        Long id=creditoConDetraccion();var anterior=manual.revisar(id);
        pagar(id,"302",com.bomerp.cobranza.cobro.entity.Cobro.MetodoPago.TRANSFERENCIA);
        assertThatThrownBy(()->manual.confirmar(id,pedido(anterior))).hasMessageContaining("cambió");
        var actual=manual.revisar(id);assertThat(actual.neto()).isEqualByComparingTo("604");
        assertThat(actual.pagadoAntes()).isEqualByComparingTo("302");assertThat(actual.cuotas()).hasSize(2);
        Long comprobante=manual.confirmar(id,pedido(actual)).id();
        pagar(id,"302",com.bomerp.cobranza.cobro.entity.Cobro.MetodoPago.TRANSFERENCIA);
        var guardado=new org.springframework.transaction.support.TransactionTemplate(transacciones).execute(t->{
            var c=comprobantes.findById(comprobante).orElseThrow();
            EnvioSunatService.precargar(c);return c;
        });
        assertThat(guardado.condicionesPago().pendiente()).isEqualByComparingTo("604");
        assertThat(guardado.condicionesPago().cuotas()).hasSize(2);
        assertThat(cobros.pagoDirectoHasta(id,LocalDate.now())).isEqualByComparingTo("604");
    }
    @Test void laConstanciaNoEsPagoDirectoYAnularUnAbonoLoExcluyeDelCredito(){
        Long id=creditoConDetraccion();
        pagar(id,"38",com.bomerp.cobranza.cobro.entity.Cobro.MetodoPago.DETRACCION);
        assertThat(manual.revisar(id).neto()).isEqualByComparingTo("906");
        var pago=pagar(id,"302",com.bomerp.cobranza.cobro.entity.Cobro.MetodoPago.TRANSFERENCIA);
        assertThat(manual.revisar(id).neto()).isEqualByComparingTo("604");
        assertThat(cobros.pagoDirectoHasta(id,LocalDate.now().minusDays(1))).isZero();
        cobros.anular(pago.id(),"Corrección de la prueba","prueba");
        assertThat(manual.revisar(id).neto()).isEqualByComparingTo("906");
    }
    @Test void vinculaElXmlDelPortalConElSaldoPosteriorAlPagoPrevio()throws Exception{
        Long id=venta();
        new org.springframework.transaction.support.TransactionTemplate(transacciones).executeWithoutResult(t->{
            var v=repo.findById(id).orElseThrow();v.setTipoPago(Venta.TipoPago.CREDITO);v.setEstadoPago(Venta.EstadoPago.PENDIENTE);
            v.pactarCuotas(List.of(new com.bomerp.ventas.venta.entity.CuotaCredito(LocalDate.now().plusDays(30),new BigDecimal("118"))));
            repo.saveAndFlush(v);
        });
        pagar(id,"40",com.bomerp.cobranza.cobro.entity.Cobro.MetodoPago.TRANSFERENCIA);
        assertThat(manual.reservarPortal(id).neto()).isEqualByComparingTo("78");
        String condiciones="""
            <cac:PaymentTerms><cbc:ID>FormaPago</cbc:ID><cbc:PaymentMeansID>Credito</cbc:PaymentMeansID><cbc:Amount currencyID="PEN">78.00</cbc:Amount></cac:PaymentTerms>
            <cac:PaymentTerms><cbc:ID>FormaPago</cbc:ID><cbc:PaymentMeansID>Cuota001</cbc:PaymentMeansID><cbc:Amount currencyID="PEN">78.00</cbc:Amount><cbc:PaymentDueDate>%s</cbc:PaymentDueDate></cac:PaymentTerms>
            """.formatted(LocalDate.now().plusDays(30));
        String contenido=new String(xml(id,"81001").getBytes(),java.nio.charset.StandardCharsets.UTF_8).replace("</Invoice>",condiciones+"</Invoice>");
        var archivo=new MockMultipartFile("archivo","portal.xml","application/xml",contenido.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Long comprobante=portal.vincular(id,archivo).id();
        var condicionesGuardadas=new org.springframework.transaction.support.TransactionTemplate(transacciones).execute(t->comprobantes.findById(comprobante).orElseThrow().condicionesPago());
        assertThat(condicionesGuardadas.pendiente()).isEqualByComparingTo("78");
        assertThat(condicionesGuardadas.pagadoAntes()).isEqualByComparingTo("40");
        assertThat(condicionesGuardadas.cuotas()).hasSize(1);
        assertThat(cobros.historial(null,id)).hasSize(1);
    }
}
