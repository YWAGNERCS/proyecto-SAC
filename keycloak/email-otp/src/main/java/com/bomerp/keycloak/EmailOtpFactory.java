package com.bomerp.keycloak;

import org.keycloak.Config;
import org.keycloak.authentication.*;
import org.keycloak.models.*;
import org.keycloak.provider.ProviderConfigProperty;
import java.util.List;

public final class EmailOtpFactory implements AuthenticatorFactory {
    public static final String ID = "sgejd-email-otp";
    @Override public Authenticator create(KeycloakSession session) { return new EmailOtpAuthenticator(); }
    @Override public String getId() { return ID; }
    @Override public String getDisplayType() { return "Código por correo"; }
    // Mailbox is a UserModel attribute, not a stored CredentialModel type.
    @Override public String getReferenceCategory() { return null; }
    @Override public String getHelpText() { return "Recibe un código en el correo registrado. Vence en 5 minutos."; }
    @Override public boolean isConfigurable() { return false; }
    @Override public boolean isUserSetupAllowed() { return false; }
    @Override public AuthenticationExecutionModel.Requirement[] getRequirementChoices() {
        return new AuthenticationExecutionModel.Requirement[]{AuthenticationExecutionModel.Requirement.ALTERNATIVE,
                AuthenticationExecutionModel.Requirement.REQUIRED,
                AuthenticationExecutionModel.Requirement.DISABLED};
    }
    @Override public List<ProviderConfigProperty> getConfigProperties() { return List.of(); }
    @Override public void init(Config.Scope config) { }
    @Override public void postInit(KeycloakSessionFactory factory) { }
    @Override public void close() { }
}
