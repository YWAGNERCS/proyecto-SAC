package com.bomerp.facturacion.sunat.integration;

import com.bomerp.facturacion.ose.integration.OseClient.Resultado;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.*;
import static org.assertj.core.api.Assertions.*;

class SunatSoapClientTest {
    private static final String ARCHIVO="20000000001-01-F001-14";
    private static String xml(String referencia,String codigo,String notas,String encoding) {
        return "<?xml version=\"1.0\" encoding=\""+encoding+"\"?>"+
            "<ApplicationResponse xmlns=\"urn:oasis:names:specification:ubl:schema:xsd:ApplicationResponse-2\" "+
            "xmlns:cac=\"urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2\" "+
            "xmlns:cbc=\"urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2\">"+
            notas+"<cac:ReceiverParty><cac:PartyIdentification><cbc:ID>20000000001</cbc:ID></cac:PartyIdentification></cac:ReceiverParty>"+
            "<cac:DocumentResponse><cac:Response><cbc:ReferenceID>"+referencia+"</cbc:ReferenceID>"+
            "<cbc:ResponseCode>"+codigo+"</cbc:ResponseCode><cbc:Description>Operación recibida: revisión</cbc:Description>"+
            "</cac:Response></cac:DocumentResponse></ApplicationResponse>";
    }
    private static byte[] zip(byte[]... documentos) throws Exception {
        var out=new ByteArrayOutputStream();
        try(var z=new ZipOutputStream(out)) {for(int i=0;i<documentos.length;i++){z.putNextEntry(new ZipEntry("R-prueba-"+i+".xml"));z.write(documentos[i]);z.closeEntry();}}
        return out.toByteArray();
    }
    private static byte[] zip(String xml) throws Exception {return zip(xml.getBytes(StandardCharsets.UTF_8));}

    @ParameterizedTest @ValueSource(strings={"UTF-8","ISO-8859-1"})
    void conservaCodificacionYNotasDelCdr(String encoding) throws Exception {
        byte[] original=zip(xml("F001-00000014","0","<cbc:Note>4031 - Revisar razón social</cbc:Note>",encoding).getBytes(Charset.forName(encoding)));
        var cdr=SunatSoapClient.leerCdr(original,ARCHIVO);
        assertThat(cdr.codigo()).isZero();assertThat(cdr.descripcion()).contains("Operación","revisión");
        assertThat(cdr.observaciones()).contains("razón social");assertThat(cdr.zipCdr()).isEqualTo(original);
        assertThat(SunatDirectoClient.clasificar(cdr)).isEqualTo(Resultado.OBSERVADO);
    }
    @ParameterizedTest @ValueSource(strings={"0","2800","4252"})
    void conservaRespuestaNumericaValida(String codigo) throws Exception {
        var cdr=SunatSoapClient.leerCdr(zip(xml("F001-14",codigo,"","UTF-8")),ARCHIVO);
        assertThat(cdr.codigo()).isEqualTo(Integer.parseInt(codigo));
        assertThat(SunatDirectoClient.clasificar(cdr)).isEqualTo(SunatDirectoClient.clasificar(Integer.parseInt(codigo)));
    }
    @ParameterizedTest @ValueSource(strings={"abc0","40000","-0","0.0",""})
    void codigoCorruptoNuncaSeTransformaEnAceptacion(String codigo) throws Exception {
        byte[] archivo=zip(xml("F001-14",codigo,"","UTF-8"));
        assertThatThrownBy(()->SunatSoapClient.leerCdr(archivo,ARCHIVO)).isInstanceOf(SunatSoapClient.SunatNoDisponibleException.class);
    }
    @Test void rechazaConstanciaDeOtraFacturaUOtroRuc() throws Exception {
        byte[] otraFactura=zip(xml("F001-15","0","","UTF-8"));
        byte[] otroRuc=zip(xml("F001-14","0","","UTF-8").replace("20000000001","20000000002"));
        assertThatThrownBy(()->SunatSoapClient.leerCdr(otraFactura,ARCHIVO)).hasMessageContaining("no corresponde");
        assertThatThrownBy(()->SunatSoapClient.leerCdr(otroRuc,ARCHIVO)).hasMessageContaining("otro RUC");
    }
    @Test void noAceptaXmlDuplicadoOCamposAmbiguos() throws Exception {
        String contenido=xml("F001-14","0","","UTF-8");
        byte[] duplicados=zip(contenido.getBytes(StandardCharsets.UTF_8),contenido.getBytes(StandardCharsets.UTF_8));
        byte[] campos=zip(contenido.replace("</cbc:ResponseCode>","</cbc:ResponseCode><cbc:ResponseCode>2800</cbc:ResponseCode>"));
        assertThatThrownBy(()->SunatSoapClient.leerCdr(duplicados,ARCHIVO)).hasMessageContaining("ambiguos");
        assertThatThrownBy(()->SunatSoapClient.leerCdr(campos,ARCHIVO)).hasMessageContaining("ambiguo");
    }
    @Test void rechazaContenidoQueNoEsCdrYXmlConEntidadesExternas() throws Exception {
        byte[] cualquiera=zip("<otro><ResponseCode>0</ResponseCode></otro>");
        byte[] externo=zip("<!DOCTYPE x [<!ENTITY e SYSTEM 'file:///no-leer'>]>"+xml("F001-14","0","","UTF-8").replace("<?xml version=\"1.0\" encoding=\"UTF-8\"?>",""));
        assertThatThrownBy(()->SunatSoapClient.leerCdr(cualquiera,ARCHIVO)).isInstanceOf(SunatSoapClient.SunatNoDisponibleException.class);
        assertThatThrownBy(()->SunatSoapClient.leerCdr(externo,ARCHIVO)).isInstanceOf(SunatSoapClient.SunatNoDisponibleException.class);
    }
    @Test void rechazaZipSinXmlYXmlDemasiadoGrande() throws Exception {
        byte[] vacio=zip(new byte[0][]);
        byte[] grande=zip(new byte[2*1024*1024+1]);
        assertThatThrownBy(()->SunatSoapClient.leerCdr(vacio,ARCHIVO)).hasMessageContaining("no trae XML");
        assertThatThrownBy(()->SunatSoapClient.leerCdr(grande,ARCHIVO)).hasMessageContaining("grande");
    }
    @Test void envioSoapLocalConservaLosBytesFirmadosYLeeLaRespuesta() throws Exception {
        var peticion=new AtomicReference<String>();var accion=new AtomicReference<String>();
        byte[] cdr=zip(xml("F001-14","0","","UTF-8"));
        HttpServer servidor=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        servidor.createContext("/billService",exchange->{
            peticion.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            accion.set(exchange.getRequestHeaders().getFirst("SOAPAction"));
            byte[] respuesta=("<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body><applicationResponse>"+
                    Base64.getEncoder().encodeToString(cdr)+"</applicationResponse></s:Body></s:Envelope>").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,respuesta.length);try(var out=exchange.getResponseBody()){out.write(respuesta);}
        });
        servidor.start();
        try {
            byte[] firmado="XML de prueba con tildes: refrigeración".getBytes(StandardCharsets.ISO_8859_1);
            var cliente=new SunatSoapClient("http://127.0.0.1:"+servidor.getAddress().getPort()+"/billService","USUARIO<&","CLAVE<&");
            var respuesta=cliente.sendBill(ARCHIVO,firmado);assertThat(respuesta.codigo()).isZero();
            assertThat(accion.get()).isEqualTo("urn:sendBill");assertThat(peticion.get()).contains("USUARIO&lt;&amp;","CLAVE&lt;&amp;",ARCHIVO+".zip");
            String content=peticion.get().split("<contentFile>")[1].split("</contentFile>")[0];
            try(var zip=new ZipInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(content)))) {
                assertThat(zip.getNextEntry().getName()).isEqualTo(ARCHIVO+".xml");assertThat(zip.readAllBytes()).isEqualTo(firmado);assertThat(zip.getNextEntry()).isNull();
            }
        } finally {servidor.stop(0);}
    }
}
