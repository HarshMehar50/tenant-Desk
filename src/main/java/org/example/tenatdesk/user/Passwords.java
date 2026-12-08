package org.example.tenatdesk.user;

import org.example.tenatdesk.common.error.ApiException;
import org.example.tenatdesk.common.error.ErrorCode;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Password hashing and the rules that bean validation alone can't express. */
@Component
public class Passwords {

    /** BCrypt only uses the first 72 bytes, and Spring Security rejects longer input. */
    private static final int BCRYPT_MAX_BYTES = 72;

    private final PasswordEncoder encoder;

    public Passwords(PasswordEncoder encoder) {
        this.encoder = encoder;
    }

    public String hash(String rawPassword) {
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "Password is too long");
        }
        return encoder.encode(rawPassword);
    }

    public static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
