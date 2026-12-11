package org.example.tenatdesk.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Optional;
import java.util.UUID;

/** The signed-in tenant user for the current request. */
public final class CurrentUser {

    private CurrentUser() {
    }

    /** The user's id (the token's {@code sub}). Only valid for tenant users, not the platform admin. */
    public static UUID id() {
        return findId().orElseThrow(() -> new IllegalStateException("No tenant user is signed in"));
    }

    /** Empty when nobody, or the platform admin, is signed in (e.g. during signup). */
    public static Optional<UUID> findId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwt)
                || jwt.getToken().getClaimAsString(TokenClaims.TENANT_ID) == null) {
            return Optional.empty();
        }
        return Optional.of(UUID.fromString(jwt.getToken().getSubject()));
    }
}
