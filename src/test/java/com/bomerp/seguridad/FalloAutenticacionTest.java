package com.bomerp.seguridad;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import tools.jackson.databind.ObjectMapper;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.assertj.core.api.Assertions.assertThat;

class FalloAutenticacionTest {
    @Test
    void falloAlInicializarKeycloakDevuelve503YPermiteReintentar() throws Exception {
        var intentos = new java.util.concurrent.atomic.AtomicInteger();
        var decoder = SecurityConfig.decodificadorConFalloControlado(token -> {
            if (intentos.getAndIncrement() == 0) {
                throw new org.springframework.security.oauth2.jwt.JwtDecoderInitializationException(
                        "Fallo interno de descubrimiento", new IllegalStateException("Read timed out"));
            }
            return org.springframework.security.oauth2.jwt.Jwt.withTokenValue(token)
                    .header("alg", "RS256").subject("usuario-prueba").build();
        });
        var provider = new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider(decoder);
        var filter = new BearerTokenAuthenticationFilter(provider::authenticate);
        filter.setAuthenticationFailureHandler(SecurityConfig.falloAutenticacion(new ObjectMapper()));
        var request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer prueba");
        var response = new MockHttpServletResponse();
        var ejecutada = new AtomicBoolean();
        filter.doFilter(request, response, (req, res) -> ejecutada.set(true));
        assertThat(ejecutada).isFalse();
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("La operación no se ejecutó")
                .doesNotContain("Read timed out", "Fallo interno");
        assertThat(decoder.decode("reintento").getSubject()).isEqualTo("usuario-prueba");
    }

    @Test
    void caidaDelServicioNoEjecutaLaOperacionYDevuelve503ConMensaje() throws Exception {
        var filter = new BearerTokenAuthenticationFilter((org.springframework.security.authentication.AuthenticationManager) authentication -> {
            throw new AuthenticationServiceException("JWKS timeout");
        });
        filter.setAuthenticationFailureHandler(SecurityConfig.falloAutenticacion(new ObjectMapper()));
        var request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer prueba");
        var response = new MockHttpServletResponse();
        var ejecutada = new AtomicBoolean();
        filter.doFilter(request, response, (req, res) -> ejecutada.set(true));
        assertThat(ejecutada).isFalse();
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("La operación no se ejecutó").doesNotContain("JWKS timeout");
    }

    @Test
    void credencialesInvalidasSiguenRechazadasCon401() throws Exception {
        var response = new MockHttpServletResponse();
        SecurityConfig.falloAutenticacion(new ObjectMapper()).onAuthenticationFailure(
                new MockHttpServletRequest(), response, new BadCredentialsException("invalid"));
        assertThat(response.getStatus()).isEqualTo(401);
    }
}
