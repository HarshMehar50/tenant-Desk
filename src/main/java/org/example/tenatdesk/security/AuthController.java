package org.example.tenatdesk.security;

import jakarta.validation.Valid;
import org.example.tenatdesk.security.dto.LoginRequest;
import org.example.tenatdesk.security.dto.PlatformLoginRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public endpoints, rate-limited per client IP (RateLimitFilter) to slow down password guessing.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /** A tenant user signs in. */
    @PostMapping("/login")
    TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    /** The platform operator signs in, for {@code /api/admin/**}. */
    @PostMapping("/platform/login")
    TokenResponse platformLogin(@Valid @RequestBody PlatformLoginRequest request) {
        return authService.platformLogin(request);
    }
}
