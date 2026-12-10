package dev.galib.fleetpulse.tenant;

import io.quarkus.security.UnauthorizedException;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.RequestScoped;

/**
 * The signed-in operator and their tenant for the current request. Every operator query is
 * scoped by {@link #tenantId()}, so one company can never read or change another company's data.
 */
@RequestScoped
public class CurrentOperator {
    private final SecurityIdentity identity;
    private UserAccount account;

    public CurrentOperator(SecurityIdentity identity) {
        this.identity = identity;
    }

    private UserAccount account() {
        if (account == null) {
            if (identity.isAnonymous()) {
                throw new UnauthorizedException();
            }
            account = UserAccount.findByUsername(identity.getPrincipal().getName())
                    .orElseThrow(UnauthorizedException::new);
        }
        return account;
    }

    public String tenantId() {
        return account().tenantId;
    }

    public String username() {
        return account().username;
    }

    public String displayName() {
        return account().displayName;
    }
}
