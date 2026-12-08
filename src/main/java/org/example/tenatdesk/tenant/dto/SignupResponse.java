package org.example.tenatdesk.tenant.dto;

import org.example.tenatdesk.security.TokenResponse;
import org.example.tenatdesk.user.dto.UserResponse;

/** The new tenant, its admin, and a token so the admin is signed in straight away. */
public record SignupResponse(TenantResponse tenant, UserResponse user, TokenResponse token) {
}
