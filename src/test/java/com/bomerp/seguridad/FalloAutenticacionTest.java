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
