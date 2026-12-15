package fr.dossierfacile.scheduler.configuration;

import org.keycloak.OAuth2Constants;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.KeycloakBuilder;
import org.keycloak.admin.client.resource.RealmResource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class KeycloakConfig {
    @Value("${keycloak.server.url}")
    private String keycloakServerUrl;
    @Value("${keycloak.server.realm}")
    private String keycloakRealm;
    @Value("${keycloak.server.client.secret}")
    private String clientSecret;
    @Value("${keycloak.server.client.id}")
    private String clientId;

    @Bean
    public Keycloak keycloak() {
        return KeycloakBuilder.builder()
                .serverUrl(keycloakServerUrl)
                .grantType(OAuth2Constants.CLIENT_CREDENTIALS)
                .realm("master")
                .clientId(clientId)
                .clientSecret(clientSecret)
                .build();
    }

    /**
     * Gives access to the tenant realm. Owners are in another realm, see OwnerKeycloakService.
     */
    @Bean
    public RealmResource tenantRealmResource(Keycloak keycloak) {
        return keycloak.realm(keycloakRealm);
    }
}
