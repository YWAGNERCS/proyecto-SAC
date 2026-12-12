package com.bomerp.keycloak;

import org.keycloak.authentication.AuthenticationFlowContext;
import org.keycloak.authentication.authenticators.conditional.ConditionalAuthenticator;
import org.keycloak.models.*;

/** Excludes the entire email branch from Keycloak's selector when unavailable. */
public final class EmailAvailableCondition implements ConditionalAuthenticator {
    @Override public boolean matchCondition(AuthenticationFlowContext c) {
        return c.getUser() != null && new EmailOtpAuthenticator().configuredFor(c.getSession(), c.getRealm(), c.getUser());
    }
    @Override public boolean requiresUser() { return true; }
    @Override public void authenticate(AuthenticationFlowContext c) { }
    @Override public void action(AuthenticationFlowContext c) { }
    @Override public boolean configuredFor(KeycloakSession s, RealmModel r, UserModel u) { return true; }
    @Override public void setRequiredActions(KeycloakSession s, RealmModel r, UserModel u) { }
    @Override public void close() { }
}
