package org.example.tenatdesk.common.error;

/**
 * Base class for expected business errors. The message is returned to the client as {@code detail},
 * so it must never contain internal details (SQL, stack traces, other tenants' data).
 */
public class ApiException extends RuntimeException {

    private final ErrorCode code;

    public ApiException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode getCode() {
        return code;
    }
}
