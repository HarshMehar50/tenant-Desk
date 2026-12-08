package org.example.tenatdesk.user;

/**
 * A user's role inside their tenant. Becomes the Spring Security authority {@code ROLE_<name>}.
 * (The platform operator's {@code PLATFORM_ADMIN} is not a tenant role and never stored here.)
 */
public enum Role {
    /** Manages the company account: users, settings. */
    ADMIN,
    /** Support staff: works on tickets. */
    AGENT,
    /** The company's end customer: raises and follows their own tickets. */
    CUSTOMER
}
