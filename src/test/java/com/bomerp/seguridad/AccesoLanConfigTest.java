package com.bomerp.seguridad;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.jwt.Jwt;
import static org.assertj.core.api.Assertions.*;

class AccesoLanConfigTest {
    private Jwt token(String issuer, Instant vencimiento) {
        var jwt=Jwt.withTokenValue("solo-prueba-del-validador").header("alg","RS256").expiresAt(vencimiento).issuedAt(Instant.now().minusSeconds(600));
        if(issuer!=null) jwt.issuer(issuer);
        return jwt.build();
    }
    @Test void admiteUnicamenteLosDosEmisoresExactosYRechazaVencidos() {
        var validador=AccesoLanConfig.validador("https://192.168.18.3:8443");
        assertThat(validador.validate(token(AccesoLanConfig.EMISOR_LOCAL,Instant.now().plusSeconds(120))).hasErrors()).isFalse();
        assertThat(validador.validate(token("https://192.168.18.3:8443/realms/bomerp",Instant.now().plusSeconds(120))).hasErrors()).isFalse();
        assertThat(validador.validate(token("https://192.168.18.4:8443/realms/bomerp",Instant.now().plusSeconds(120))).hasErrors()).isTrue();
        assertThat(validador.validate(token(null,Instant.now().plusSeconds(120))).hasErrors()).isTrue();
        assertThat(validador.validate(token(AccesoLanConfig.EMISOR_LOCAL,Instant.now().minusSeconds(120))).hasErrors()).isTrue();
    }
    @ParameterizedTest @ValueSource(strings={"http://192.168.18.3:8443","https://192.168.18.3:8080","https://example.com:8443","https://8.8.8.8:8443","https://192.168.18.3:8443/path","https://192.168.18.3:8443?x=1","https://usuario@192.168.18.3:8443","https://192.168.18.999:8443"})
    void rechazaOrigenesExternosOAmbiguos(String origen){
        assertThatThrownBy(()->AccesoLanConfig.validarOrigen(origen)).isInstanceOf(IllegalArgumentException.class);
    }
}
