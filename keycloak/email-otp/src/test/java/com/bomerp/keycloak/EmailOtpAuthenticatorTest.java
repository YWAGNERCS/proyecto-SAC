package com.bomerp.keycloak;

import jakarta.ws.rs.core.MultivaluedHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.keycloak.authentication.AuthenticationFlowContext;
import org.keycloak.email.EmailException;
import org.keycloak.email.EmailSenderProvider;
import org.keycloak.forms.login.LoginFormsProvider;
import org.keycloak.models.*;
import org.keycloak.sessions.AuthenticationSessionModel;
import org.keycloak.sessions.RootAuthenticationSessionModel;
import org.keycloak.http.HttpRequest;
import org.mockito.ArgumentCaptor;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EmailOtpAuthenticatorTest {
    EmailOtpAuthenticator auth;
    AuthenticationFlowContext c;
    KeycloakSession session;
    RealmModel realm;
    UserModel user;
    AuthenticationSessionModel login;
    EmailSenderProvider mail;
    SingleUseObjectProvider cache;
    MultivaluedHashMap<String,String> fields;
    Map<String,String> notes;
    Map<String,Map<String,String>> entries;

    @BeforeEach void setup() {
        auth = spy(new EmailOtpAuthenticator());
        doReturn(1_000L).when(auth).now();
        c = mock(AuthenticationFlowContext.class);
        session = mock(KeycloakSession.class);
        realm = mock(RealmModel.class);
        user = mock(UserModel.class);
        login = mock(AuthenticationSessionModel.class);
        mail = mock(EmailSenderProvider.class);
        cache = mock(SingleUseObjectProvider.class);
        fields = new MultivaluedHashMap<>();
        notes = new HashMap<>();
        entries = new ConcurrentHashMap<>();
        when(c.getSession()).thenReturn(session);
        when(c.getRealm()).thenReturn(realm);
        when(c.getUser()).thenReturn(user);
        when(c.getAuthenticationSession()).thenReturn(login);
        when(session.singleUseObjects()).thenReturn(cache);
        when(session.getProvider(EmailSenderProvider.class)).thenReturn(mail);
        when(realm.getId()).thenReturn("realm");
        when(realm.getSmtpConfig()).thenReturn(Map.of("host", "smtp.invalid"));
        when(user.getId()).thenReturn("user");
        when(user.isEnabled()).thenReturn(true);
        when(user.getEmail()).thenReturn("persona@company.pe");
        var root = mock(RootAuthenticationSessionModel.class);
        when(root.getId()).thenReturn("root");
        when(login.getParentSession()).thenReturn(root);
        when(login.getTabId()).thenReturn("tab");
        when(login.getAuthNote(anyString())).thenAnswer(i -> notes.get(i.getArgument(0)));
        doAnswer(i -> { notes.put(i.getArgument(0), i.getArgument(1)); return null; }).when(login).setAuthNote(anyString(), anyString());
        doAnswer(i -> { notes.remove(i.getArgument(0)); return null; }).when(login).removeAuthNote(anyString());
        when(cache.get(anyString())).thenAnswer(i -> entries.get(i.getArgument(0)));
        when(cache.remove(anyString())).thenAnswer(i -> entries.remove(i.getArgument(0)));
        when(cache.contains(anyString())).thenAnswer(i -> entries.containsKey(i.getArgument(0)));
        when(cache.putIfAbsent(anyString(), anyLong())).thenAnswer(i -> entries.putIfAbsent(i.getArgument(0), Map.of()) == null);
        doAnswer(i -> { entries.put(i.getArgument(0), i.getArgument(2)); return null; }).when(cache).put(anyString(), anyLong(), anyMap());
        var request = mock(HttpRequest.class);
        when(c.getHttpRequest()).thenReturn(request);
        when(request.getDecodedFormParameters()).thenReturn(fields);
        when(c.form()).thenReturn(mock(LoginFormsProvider.class, RETURNS_SELF));
    }
    void send() { fields.putSingle("operation", "send"); auth.action(c); }
    String sentCode() throws Exception {
        var body = ArgumentCaptor.forClass(String.class);
        verify(mail, atLeastOnce()).send(anyMap(), eq(user), anyString(), body.capture(), anyString());
        return body.getValue().split(": ")[1].substring(0, 6);
    }
    void verifyCode(String code) { fields.putSingle("operation", "verify"); fields.putSingle("emailCode", code); auth.action(c); }
    void cooldownElapsed() { entries.remove("sgejd-email:realm:user:cooldown"); }

    @Test void openingPageDoesNotSendOrAuthenticate() throws Exception {
        auth.authenticate(c);
        verifyNoInteractions(mail);
        verify(c, never()).success();
    }
    @Test void validCodeVerifiesEmailAndCanOnlyBeUsedOnce() throws Exception {
        send(); verifyCode(sentCode()); verifyCode(sentCode());
        verify(c, times(1)).success();
        verify(user, times(1)).setEmailVerified(true);
        assertNull(notes.get(EmailOtpAuthenticator.NOTE));
    }
    @Test void storedCodeIsHashed() throws Exception {
        send();
        var record = entries.get("sgejd-email-code:" + notes.get(EmailOtpAuthenticator.NOTE));
        assertEquals(64, record.get("digest").length());
        assertFalse(record.values().contains(sentCode()));
    }
    @Test void wrongCodeCannotVerifyMailbox() throws Exception {
        send();
        verifyCode("bad");
        verify(c, never()).success();
        verify(user, never()).setEmailVerified(true);
        verifyCode(sentCode()); verify(c).success();
    }
    @Test void fiveFailuresLockEvenAfterResendAndNewTab() throws Exception {
        send(); String correct = sentCode();
        for (int i=0; i<5; i++) verifyCode("invalid");
        cooldownElapsed(); send(); verifyCode(correct);
        verify(c, never()).success();
        verify(mail, times(1)).send(anyMap(), eq(user), anyString(), anyString(), anyString());
    }
    @Test void codeExpiresAtFiveMinutes() throws Exception {
        send(); String correct = sentCode(); doReturn(1_300L).when(auth).now(); verifyCode(correct);
        verify(c, never()).success();
    }
    @Test void immediateResendDoesNotSendAgain() throws Exception {
        send(); send();
        verify(mail, times(1)).send(anyMap(), eq(user), anyString(), anyString(), anyString());
    }
    @Test void onlyFiveSendsPerUserPerFifteenMinutes() throws Exception {
        for (int i=0; i<7; i++) { cooldownElapsed(); send(); }
        verify(mail, times(5)).send(anyMap(), eq(user), anyString(), anyString(), anyString());
    }
    @Test void resendingInvalidatesPreviousCodeRecord() throws Exception {
        send(); String previousNonce = notes.get(EmailOtpAuthenticator.NOTE);
        cooldownElapsed(); send();
        assertFalse(entries.containsKey("sgejd-email-code:" + previousNonce));
        assertNotEquals(previousNonce, notes.get(EmailOtpAuthenticator.NOTE));
    }
    @Test void differentTabCannotUseCode() throws Exception {
        send(); String code = sentCode(); when(login.getTabId()).thenReturn("another-tab"); verifyCode(code);
        verify(c, never()).success();
    }
    @Test void changedRecipientInvalidatesCode() throws Exception {
        send(); String code = sentCode(); when(user.getEmail()).thenReturn("other@company.pe"); verifyCode(code);
        verify(c, never()).success();
        verify(user, never()).setEmailVerified(true);
    }
    @Test void atomicConsumptionFailureCannotAuthenticate() throws Exception {
        send(); String code = sentCode();
        when(cache.remove(startsWith("sgejd-email-code:"))).thenReturn(null);
        verifyCode(code); verify(c, never()).success();
    }
    @Test void smtpFailureInvalidatesCodeAndDoesNotAuthenticate() throws Exception {
        doThrow(new EmailException("smtp failed")).when(mail).send(anyMap(), eq(user), anyString(), anyString(), anyString());
        send(); assertNull(notes.get(EmailOtpAuthenticator.NOTE)); verify(c, never()).success();
    }
    @Test void noMailboxOrTestMailboxIsUnavailable() {
        when(user.getEmail()).thenReturn("lucy@jd.test");
        assertFalse(auth.configuredFor(session, realm, user));
        auth.authenticate(c); verify(c).attempted(); verify(c, never()).success();
        when(user.getEmail()).thenReturn(null); assertFalse(auth.configuredFor(session, realm, user));
    }
    @Test void recipientIsMasked() { assertEquals("p***@company.pe", EmailOtpAuthenticator.mask("persona@company.pe")); }
}
