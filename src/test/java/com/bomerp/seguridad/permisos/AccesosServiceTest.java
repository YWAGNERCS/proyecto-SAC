package com.bomerp.seguridad.permisos;

import com.bomerp.config.RecursoNoEncontradoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccesosServiceTest {
    final KeycloakAdminClient keycloak = mock(KeycloakAdminClient.class);
    final AccesosService service = new AccesosService(keycloak);
    final ObjectMapper json = new ObjectMapper();
    JsonNode nodo(String texto) { return json.readTree(texto); }

    @BeforeEach void preparar() {
        when(keycloak.usuarios()).thenReturn(List.of(nodo("""
                {"id":"u1","username":"lisandro","firstName":"Lisandro","enabled":true}
                """), nodo("""
                {"id":"u2","username":"lucy","enabled":true}
                """), nodo("""
                {"id":"svc","username":"service-account-backend","enabled":true}
                """)));
        when(keycloak.rolesDe("u1")).thenReturn(List.of("ADMIN"));
        when(keycloak.rolesDe("u2")).thenReturn(List.of("ASISTENTE", "PERM_DEVOLUCIONES"));
        when(keycloak.rolesDe("svc")).thenReturn(List.of("ADMIN"));
        when(keycloak.sesionesDe("u1")).thenReturn(List.of(nodo("""
                {"id":"sesion-1","ipAddress":"192.0.2.1","start":1797019200000,
                 "lastAccess":1797019260000,"clients":{"cliente-1":"bomerp-frontend"}}
                """)));
    }

    @Test void muestraSoloMetadatosSinSecretosNiCredencialesDeServicio() {
        when(keycloak.credencialesDe("u1")).thenReturn(List.of(nodo("""
                {"id":"factor-privado","type":"otp","userLabel":"Mi celular","createdDate":1797019200000,
                 "secretData":"SECRETO-OTP","credentialData":"DATOS-INTERNOS"}
                """), nodo("""
                {"type":"password","secretData":"HASH-PRIVADO"}
                """), nodo("""
                {"type":"recovery-authn-codes","secretData":"CODIGOS-PRIVADOS"}
                """)));
        var cuentas = service.listar("u1", "sesion-1");
        assertThat(cuentas).hasSize(2);
        var c = cuentas.stream().filter(x -> x.id().equals("u1")).findFirst().orElseThrow();
        assertThat(c.autenticadores()).hasSize(1);
        assertThat(c.autenticadores().getFirst().nombre()).isEqualTo("Mi celular");
        assertThat(c.recuperacionConfigurada()).isTrue();
        assertThat(c.sesiones().getFirst().actual()).isTrue();
        assertThat(c.sesiones().getFirst().aplicaciones()).containsExactly("SGE-JD");
        assertThat(json.writeValueAsString(cuentas)).doesNotContain("SECRETO-OTP", "HASH-PRIVADO",
                "CODIGOS-PRIVADOS", "DATOS-INTERNOS", "factor-privado", "secretData", "credentialData");
        verify(keycloak, never()).credencialesDe("svc");
        verify(keycloak, never()).sesionesDe("svc");
    }

    @Test void cerrarVerificaLaCuentaPropietariaYReconoceLaSesionActual() {
        var respuesta = service.cerrar("u1", "sesion-1", "u1", "sesion-1");
        assertThat(respuesta.sesionActual()).isTrue();
        assertThat(respuesta.mensaje()).contains("5 minutos");
        verify(keycloak).cerrarSesion("sesion-1");
    }

    @Test void noCierraUnaSesionDeOtraCuentaNiUnaSesionDesaparecida() {
        assertThatThrownBy(() -> service.cerrar("u2", "sesion-1", "u1", "otra"))
                .isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> service.cerrar("u1", "no-existe", "u1", "otra"))
                .isInstanceOf(RecursoNoEncontradoException.class);
        verify(keycloak, never()).cerrarSesion(anyString());
    }

    @Test void noPermiteCerrarCuentasDeServicio() {
        assertThatThrownBy(() -> service.cerrar("svc", "sesion-svc", "u1", "otra"))
                .isInstanceOf(RecursoNoEncontradoException.class);
        verify(keycloak, never()).cerrarSesion(anyString());
    }

    @Test void noMarcaComoPropiaUnaSesionSiElUsuarioNoCoincide() {
        assertThat(service.listar("u2", "sesion-1").stream().flatMap(c -> c.sesiones().stream()))
                .noneMatch(AccesosService.Sesion::actual);
    }

    @Test void unFalloDeCierreNoSeAnunciaComoExitoso() {
        doThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE))
                .when(keycloak).cerrarSesion("sesion-1");
        assertThatThrownBy(() -> service.cerrar("u1", "sesion-1", "u1", "otra"))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
    }
}
