package org.example.tenatdesk.security;

import org.example.tenatdesk.config.AuthProperties;
import org.example.tenatdesk.user.User;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;

/**
 * Issues signed access tokens. They are stateless: the tenant and role are inside the token, so
 * a role change or a disabled account takes effect when the current token expires (default 15 minutes).
 * A suspended tenant is blocked immediately, because {@code TenantFilter} checks the tenant on every request.
 */
@Service
public class TokenService {

    private final JwtEncoder encoder;
    private final AuthProperties.Jwt settings;
    private final Clock clock;

    public TokenService(JwtEncoder encoder, AuthProperties properties, Clock clock) {
        this.encoder = encoder;
        this.settings = properties.jwt();
        this.clock = clock;
    }

    public TokenResponse issueForUser(User user) {
        return issue(user.getId().toString(), claims -> claims
                .claim(TokenClaims.TENANT_ID, user.getTenantId().toString())
                .claim(TokenClaims.ROLES, List.of(user.getRole().name()))
                .claim(TokenClaims.EMAIL, user.getEmail()));
    }

    public TokenResponse issueForPlatformAdmin(String username) {
        return issue("platform:" + username, claims -> claims
                .claim(TokenClaims.ROLES, List.of(TokenClaims.PLATFORM_ADMIN_ROLE)));
    }

    private TokenResponse issue(String subject, Consumer<JwtClaimsSet.Builder> customizer) {
        Instant now = clock.instant();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(settings.issuer())
                .subject(subject)
                .issuedAt(now)
                .expiresAt(now.plus(settings.accessTokenTtl()));
        customizer.accept(claims);

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        return new TokenResponse(token, "Bearer", settings.accessTokenTtl().toSeconds());
    }
}
