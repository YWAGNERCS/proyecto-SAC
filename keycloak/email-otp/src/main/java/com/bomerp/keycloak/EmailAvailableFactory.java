package com.bomerp.keycloak;

import org.keycloak.Config;
import org.keycloak.authentication.*;
import org.keycloak.models.*;
import org.keycloak.provider.ProviderConfigProperty;
import java.util.List;

public final class EmailAvailableFactory implements AuthenticatorFactory {
    @Override public Authenticator create(KeycloakSession session) { return new EmailAvailableCondition(); }
    @Override public String getId() { return "sgejd-email-available"; }
    @Override public String getDisplayType() { return "Condición: correo disponible"; }
    @Override public String getReferenceCategory() { return null; }
    @Override public String getHelpText() { return "Oculta la alternativa si falta un correo real o SMTP."; }
    @Override public boolean isConfigurable() { return false; }
    @Override public boolean isUserSetupAllowed() { return false; }
    @Override public AuthenticationExecutionModel.Requirement[] getRequirementChoices() {
        return new AuthenticationExecutionModel.Requirement[]{AuthenticationExecutionModel.Requirement.REQUIRED,
                AuthenticationExecutionModel.Requirement.DISABLED};
    }
    @Override public List<ProviderConfigProperty> getConfigProperties() { return List.of(); }
    @Override public void init(Config.Scope config) { }
    @Override public void postInit(KeycloakSessionFactory factory) { }
    @Override public void close() { }
}
