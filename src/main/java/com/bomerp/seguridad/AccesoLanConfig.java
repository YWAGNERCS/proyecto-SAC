package com.bomerp.seguridad;

import java.net.URI;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/** Solo desarrollo: admite el emisor local y el emisor HTTPS de la Wi-Fi expresamente configurada. */
@Configuration
@Profile("lan & !prod")
public class AccesoLanConfig {
    static final String EMISOR_LOCAL = "http://localhost:38080/realms/bomerp";

    @Bean
    JwtDecoder decodificadorLan(@Value("${app.lan.origin}") String origen) {
        var decoder = NimbusJwtDecoder.withJwkSetUri(EMISOR_LOCAL + "/protocol/openid-connect/certs").build();
        decoder.setJwtValidator(validador(origen));
        return decoder;
    }

    static String validarOrigen(String origen) {
        URI uri = URI.create(origen);
        String host = uri.getHost();
        if (!"https".equals(uri.getScheme()) || host == null || uri.getPort() != 8443
                || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !(uri.getPath().isEmpty() || uri.getPath().equals("/"))) {
            throw new IllegalArgumentException("La Wi-Fi requiere un origen HTTPS privado en el puerto 8443.");
        }
        String[] partes = host.split("\\.");
        if (partes.length != 4) throw new IllegalArgumentException("Indique una IPv4 privada para la Wi-Fi.");
        int[] ip = new int[4];
        for (int i = 0; i < 4; i++) {
            if (!partes[i].matches("0|[1-9]\\d{0,2}")) throw new IllegalArgumentException("IPv4 inválida.");
            ip[i] = Integer.parseInt(partes[i]);
            if (ip[i] > 255) throw new IllegalArgumentException("IPv4 inválida.");
        }
        if (!(ip[0] == 10 || ip[0] == 172 && ip[1] >= 16 && ip[1] <= 31 || ip[0] == 192 && ip[1] == 168)) {
            throw new IllegalArgumentException("La Wi-Fi solo admite direcciones privadas RFC 1918.");
        }
        return "https://" + host + ":8443";
    }

    static OAuth2TokenValidator<Jwt> validador(String origen) {
        Set<String> emisores = Set.of(EMISOR_LOCAL, validarOrigen(origen) + "/realms/bomerp");
        OAuth2TokenValidator<Jwt> emisor = jwt -> jwt.getClaimAsString("iss") != null && emisores.contains(jwt.getClaimAsString("iss"))
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Emisor no autorizado para esta prueba Wi-Fi.", null));
        // Nimbus conserva la comprobación criptográfica; también se validan vencimiento y nbf.
        return new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefault(), emisor);
    }
}
