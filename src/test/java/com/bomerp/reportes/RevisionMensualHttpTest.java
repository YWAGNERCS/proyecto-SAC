package com.bomerp.reportes;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import java.util.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

@SpringBootTest(properties={
 "spring.datasource.url=jdbc:h2:mem:revision-cierre;MODE=Oracle;DB_CLOSE_DELAY=-1", "spring.datasource.username=sa", "spring.datasource.password=",
 "spring.jpa.hibernate.ddl-auto=create-drop", "spring.jpa.properties.hibernate.default_schema=", "spring.sql.init.mode=never",
 "spring.mail.username=", "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:1/keys", "app.facturacion.modo=simulado"
})
@AutoConfigureMockMvc
class RevisionMensualHttpTest {
 @Autowired MockMvc mvc;
 @Autowired JwtAuthenticationConverter roles;
 @org.springframework.test.context.bean.override.mockito.MockitoBean com.bomerp.notificaciones.notificacion.service.NotificadorCorreo correo;
 @org.springframework.test.context.bean.override.mockito.MockitoBean com.bomerp.facturacion.ose.integration.OseClient sunat;
 @org.springframework.test.context.bean.override.mockito.MockitoBean com.bomerp.seguridad.permisos.KeycloakAdminClient keycloak;
 @org.springframework.test.context.bean.override.mockito.MockitoBean com.bomerp.compras.compra.service.CompraService compras;
 @org.springframework.test.context.bean.override.mockito.MockitoBean com.bomerp.facturacion.facturacion.service.FacturacionService facturacion;
 @Test void revisionDeCompraSeGuardaYSeRecuperaConSuPeriodoYSustento() throws Exception {
  var c=new com.bomerp.compras.compra.entity.Compra();c.setId(81L);c.setFechaCompra(java.time.LocalDate.of(2026,10,5));
  c.setProveedor(new com.bomerp.proveedores.proveedor.entity.Proveedor());c.setMoneda(com.bomerp.catalogo.producto.entity.Producto.Moneda.SOLES);c.fijarTotalConIgv(new java.math.BigDecimal("118"));
  org.mockito.Mockito.when(compras.buscarPorId(81L)).thenReturn(Optional.of(c));
  org.mockito.Mockito.when(compras.buscar(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any())).thenReturn(List.of(c));
  var usuario=jwt().jwt(j->j.subject("lucy-prueba").claim("preferred_username","lucy-prueba").claim("realm_access",Map.of("roles",List.of("ASISTENTE"))))
    .authorities(j->roles.convert(j).getAuthorities());
  mvc.perform(put("/api/v1/admin/reportes/cierre-mensual/revision/documentos/COMPRA:81").with(usuario).contentType(MediaType.APPLICATION_JSON).content("""
    {"periodo":"2026-11","estadoCredito":"VALIDADO","creditoValidado":12,"sustento":"Revisión parcial conciliada","version":null}
    """)).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0)).andExpect(jsonPath("$.creditoValidado").value(12));
  mvc.perform(get("/api/v1/admin/reportes/cierre-mensual/revision/documentos?origen=2026-10").with(usuario))
    .andExpect(status().isOk()).andExpect(jsonPath("$[0].periodo").value("2026-11")).andExpect(jsonPath("$[0].usuario").value("lucy-prueba"));
 }
 @Test void asistenteGuardaSaldoPersistenteYRechazaVersionObsoleta() throws Exception {
  var usuario=jwt().jwt(j->j.subject("lucy-prueba").claim("preferred_username","lucy-prueba").claim("realm_access",Map.of("roles",List.of("ASISTENTE"))))
    .authorities(j->roles.convert(j).getAuthorities());
  String ruta="/api/v1/admin/reportes/cierre-mensual/revision/saldos/2026-11";
  mvc.perform(get(ruta)).andExpect(status().isUnauthorized());
  mvc.perform(put(ruta).with(usuario).contentType(MediaType.APPLICATION_JSON).content("""
    {"igv":50,"renta":3,"sustento":"Saldo conciliado con declaración anterior","version":null}
    """)).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0)).andExpect(jsonPath("$.usuario").value("lucy-prueba"));
  mvc.perform(get(ruta).with(usuario)).andExpect(status().isOk()).andExpect(jsonPath("$.igv").value(50));
  mvc.perform(put(ruta).with(usuario).contentType(MediaType.APPLICATION_JSON).content("""
    {"igv":100,"renta":0,"sustento":"Revisión desactualizada","version":null}
    """)).andExpect(status().isConflict());
  mvc.perform(get("/api/v1/admin/reportes/cierre-mensual?anio=2026&mes=11").with(usuario)).andExpect(status().isOk())
    .andExpect(jsonPath("$.fiscal.totales[0].saldoIgvAnterior").value(50))
    .andExpect(jsonPath("$.fiscal.totales[0].saldoRentaSiguiente").value(3));
 }
}
