package org.example.tenatdesk.tenant;

public enum TenantStatus {
    /** Normal operation. */
    ACTIVE,
    /** All tenant-scoped requests are rejected with 403 TENANT_SUSPENDED; data is kept. */
    SUSPENDED
}
