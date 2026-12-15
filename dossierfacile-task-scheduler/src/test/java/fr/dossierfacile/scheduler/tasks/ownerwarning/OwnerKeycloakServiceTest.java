package fr.dossierfacile.scheduler.tasks.ownerwarning;

import fr.dossierfacile.common.entity.Owner;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.admin.client.resource.UsersResource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OwnerKeycloakServiceTest {

    private final UsersResource ownerRealmUsers = mock(UsersResource.class);
    private OwnerKeycloakService service;
    private Owner owner;

    @BeforeEach
    void setUp() {
        Keycloak keycloak = mock(Keycloak.class);
        RealmResource ownerRealm = mock(RealmResource.class);
        when(keycloak.realm("dossier-facile-owner")).thenReturn(ownerRealm);
        when(ownerRealm.users()).thenReturn(ownerRealmUsers);
        service = new OwnerKeycloakService(keycloak, "dossier-facile-owner");
        owner = new Owner();
        owner.setId(7L);
        owner.setKeycloakId("kc-7");
    }

    @ParameterizedTest
    @ValueSource(ints = {204, 404})
    void should_delete_the_account_from_the_owner_realm(int status) {
        when(ownerRealmUsers.delete("kc-7")).thenReturn(Response.status(status).build());

        assertThatCode(() -> service.deleteAccount(owner)).doesNotThrowAnyException();

        verify(ownerRealmUsers).delete("kc-7");
    }

    @ParameterizedTest
    @ValueSource(ints = {403, 500})
    void should_fail_when_keycloak_refuses_the_deletion(int status) {
        when(ownerRealmUsers.delete("kc-7")).thenReturn(Response.status(status).build());

        assertThatThrownBy(() -> service.deleteAccount(owner))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("owner 7")
                .hasMessageContaining("status " + status);
    }

    @Test
    void should_skip_an_owner_without_keycloak_account() {
        owner.setKeycloakId(null);

        service.deleteAccount(owner);

        verifyNoInteractions(ownerRealmUsers);
    }
}
