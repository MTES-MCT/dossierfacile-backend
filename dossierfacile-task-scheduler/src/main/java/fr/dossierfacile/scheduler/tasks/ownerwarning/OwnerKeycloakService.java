package fr.dossierfacile.scheduler.tasks.ownerwarning;

import fr.dossierfacile.common.entity.Owner;
import jakarta.ws.rs.core.Response;
import lombok.extern.slf4j.Slf4j;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.RealmResource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Manages the Keycloak accounts of owners, which are not in the same realm as tenants.
 */
@Slf4j
@Service
class OwnerKeycloakService {

    private final RealmResource ownerRealm;

    OwnerKeycloakService(Keycloak keycloak, @Value("${keycloak.server.owner.realm}") String ownerRealmName) {
        this.ownerRealm = keycloak.realm(ownerRealmName);
    }

    /**
     * Deletes the Keycloak account of the owner. An account that no longer exists is not an error.
     *
     * @throws IllegalStateException if Keycloak refuses the deletion
     */
    void deleteAccount(Owner owner) {
        if (owner.getKeycloakId() == null) {
            return;
        }
        try (Response response = ownerRealm.users().delete(owner.getKeycloakId())) {
            int status = response.getStatus();
            if (status == 404) {
                log.warn("Owner {} has no account left in Keycloak", owner.getId());
            } else if (status != 204) {
                throw new IllegalStateException(
                        "Keycloak refused to delete the account of owner " + owner.getId() + " (status " + status + ")");
            }
        }
    }
}
