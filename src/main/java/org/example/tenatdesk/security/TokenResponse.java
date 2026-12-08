package org.example.tenatdesk.security;

/** OAuth2-style token response. {@code expiresIn} is in seconds. */
public record TokenResponse(String accessToken, String tokenType, long expiresIn) {
}
