package com.bomerp.catalogo;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.Locale;

/** La misma identidad de importación aunque cambien mayúsculas, tildes o espacios. */
public final class ClaveCatalogo {
    private ClaveCatalogo() {}
    public static String normalizar(String nombre) {
        return Normalizer.normalize(nombre.replace('\u00a0', ' '), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }
    public static String hash(String nombre) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(normalizar(nombre).getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
