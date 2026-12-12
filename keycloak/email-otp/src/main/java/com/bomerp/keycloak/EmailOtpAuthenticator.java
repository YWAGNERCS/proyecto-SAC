package com.bomerp.keycloak;

import jakarta.ws.rs.core.Response;
import org.keycloak.authentication.AuthenticationFlowContext;
import org.keycloak.authentication.AuthenticationFlowError;
import org.keycloak.authentication.Authenticator;
import org.keycloak.email.EmailException;
import org.keycloak.email.EmailSenderProvider;
import org.keycloak.models.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;

/** Password must have succeeded before this execution. No codes or mail bodies are logged. */
public final class EmailOtpAuthenticator implements Authenticator {
    static final String NOTE = "sgejd.email.nonce";
    static final long TTL = 300;
    private static final SecureRandom RANDOM = new SecureRandom();

    @Override public boolean requiresUser() { return true; }
    @Override public boolean configuredFor(KeycloakSession session, RealmModel realm, UserModel user) {
        String address = user.getEmail();
        return user.isEnabled() && address != null && address.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")
                && !address.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(test|invalid|example)$")
                && !realm.getSmtpConfig().getOrDefault("host", "").isBlank();
    }
    @Override public void setRequiredActions(KeycloakSession session, RealmModel realm, UserModel user) { }
    @Override public void close() { }

    @Override public void authenticate(AuthenticationFlowContext context) {
        if (!configuredFor(context.getSession(), context.getRealm(), context.getUser())) {
            context.attempted();
            return;
        }
        show(context, null);
    }

    @Override public void action(AuthenticationFlowContext context) {
        if (!configuredFor(context.getSession(), context.getRealm(), context.getUser())) {
            context.failure(AuthenticationFlowError.INVALID_USER);
            return;
        }
        String operation = context.getHttpRequest().getDecodedFormParameters().getFirst("operation");
        if ("send".equals(operation)) send(context);
        else if ("verify".equals(operation)) verify(context);
        else show(context, "Elige enviar el código o escribe el que recibiste.");
    }

    private String owner(AuthenticationFlowContext c) {
        return "sgejd-email:" + c.getRealm().getId() + ":" + c.getUser().getId();
    }
    private SingleUseObjectProvider store(AuthenticationFlowContext c) { return c.getSession().singleUseObjects(); }
    private String key(String nonce) { return "sgejd-email-code:" + nonce; }

    private void send(AuthenticationFlowContext c) {
        var cache = store(c);
        if (cache.contains(owner(c) + ":fail:4")) {
            show(c, "Hubo demasiados intentos. Espera 5 minutos o usa el código del celular.");
            return;
        }
        // Realm/user keys also limit fresh tabs and new authentication sessions.
        if (!cache.putIfAbsent(owner(c) + ":cooldown", 60)) {
            show(c, "Espera un minuto antes de pedir otro código.");
            return;
        }
        if (!takeSlot(cache, owner(c) + ":send:", 5, 900)) {
            show(c, "Ya pediste varios códigos. Espera 15 minutos o usa el celular.");
            return;
        }
        clear(c);
        String code = String.format(java.util.Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
        String nonce = HexFormat.of().formatHex(RANDOM.generateSeed(32));
        String email = c.getUser().getEmail();
        Map<String,String> data = Map.of("digest", digest(binding(c, nonce, email, code)),
                "email", email, "expires", Long.toString(now() + TTL));
        cache.put(key(nonce), TTL, data);
        c.getAuthenticationSession().setAuthNote(NOTE, nonce);
        try {
            c.getSession().getProvider(EmailSenderProvider.class).send(c.getRealm().getSmtpConfig(), c.getUser(),
                    "Tu código de acceso a SGE-JD",
                    "Tu código de acceso a SGE-JD es: " + code + "\n\nVence en 5 minutos y sirve una sola vez. "
                            + "No lo compartas. Si no solicitaste este código, no lo uses y avisa al administrador.",
                    "<p>Tu código de acceso a <strong>SGE-JD</strong> es:</p><p style=\"font-size:28px;letter-spacing:6px\"><strong>"
                            + code + "</strong></p><p>Vence en 5 minutos y sirve una sola vez. No lo compartas.</p>"
                            + "<p>Si no lo solicitaste, no lo uses y avisa al administrador.</p>");
            show(c, null);
        } catch (EmailException e) {
            clear(c);
            // Do not expose SMTP settings, recipient details, exception messages or codes.
            show(c, "No se pudo enviar el correo. Espera un minuto e inténtalo otra vez, o usa el celular.");
        }
    }

    private void verify(AuthenticationFlowContext c) {
        var cache = store(c);
        if (cache.contains(owner(c) + ":fail:4")) {
            clear(c);
            show(c, "Hubo demasiados intentos. Espera 5 minutos o usa el código del celular.");
            return;
        }
        String nonce = c.getAuthenticationSession().getAuthNote(NOTE);
        var data = nonce == null ? null : cache.get(key(nonce));
        if (data == null || now() >= Long.parseLong(data.get("expires"))
                || !c.getUser().getEmail().equals(data.get("email"))) {
            clear(c);
            show(c, "El código venció o ya se usó. Pide uno nuevo.");
            return;
        }
        String code = c.getHttpRequest().getDecodedFormParameters().getFirst("emailCode");
        if (code == null || !code.matches("[0-9]{6}") || !MessageDigest.isEqual(
                data.get("digest").getBytes(StandardCharsets.UTF_8),
                digest(binding(c, nonce, data.get("email"), code)).getBytes(StandardCharsets.UTF_8))) {
            takeSlot(cache, owner(c) + ":fail:", 5, 300);
            if (cache.contains(owner(c) + ":fail:4")) clear(c);
            c.failureChallenge(AuthenticationFlowError.INVALID_CREDENTIALS,
                    form(c, "El código no es correcto. Revisa el último correo que recibiste."));
            return;
        }
        // Atomic remove: two simultaneous submissions cannot both authenticate.
        if (cache.remove(key(nonce)) == null) {
            clear(c);
            show(c, "Este código ya se usó. Pide uno nuevo.");
            return;
        }
        c.getAuthenticationSession().removeAuthNote(NOTE);
        // Ownership is confirmed only after the received code has been validated.
        c.getUser().setEmailVerified(true);
        c.success();
    }

    static boolean takeSlot(SingleUseObjectProvider cache, String prefix, int limit, long seconds) {
        for (int i = 0; i < limit; i++) if (cache.putIfAbsent(prefix + i, seconds)) return true;
        return false;
    }
    private String binding(AuthenticationFlowContext c, String nonce, String email, String code) {
        return owner(c) + ":" + c.getAuthenticationSession().getParentSession().getId() + ":"
                + c.getAuthenticationSession().getTabId() + ":" + nonce + ":" + email + ":" + code;
    }
    static String digest(String input) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    long now() { return System.currentTimeMillis() / 1000; }
    private void clear(AuthenticationFlowContext c) {
        String nonce = c.getAuthenticationSession().getAuthNote(NOTE);
        if (nonce != null) store(c).remove(key(nonce));
        c.getAuthenticationSession().removeAuthNote(NOTE);
    }
    private void show(AuthenticationFlowContext c, String message) { c.challenge(form(c, message)); }
    private Response form(AuthenticationFlowContext c, String message) {
        var form = c.form().setAttribute("maskedEmail", mask(c.getUser().getEmail()))
                .setAttribute("codeSent", c.getAuthenticationSession().getAuthNote(NOTE) != null);
        if (message != null) form.setError(message);
        return form.createForm("sgejd-email-otp.ftl");
    }
    static String mask(String email) {
        int at = email.indexOf('@');
        return email.substring(0, 1) + "***" + email.substring(at);
    }
}
