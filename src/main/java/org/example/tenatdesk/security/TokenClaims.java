package org.example.tenatdesk.security;

/** Custom claims in our access tokens (besides the standard sub, iss, iat, exp). */
public final class TokenClaims {

    /** UUID of the user's tenant. Absent on platform-admin tokens. */
    public static final String TENANT_ID = "tenant_id";
    /** Role names without the ROLE_ prefix, e.g. ["ADMIN"]. */
    public static final String ROLES = "roles";
    public static final String EMAIL = "email";

    public static final String PLATFORM_ADMIN_ROLE = "PLATFORM_ADMIN";

    private TokenClaims() {
    }
}
