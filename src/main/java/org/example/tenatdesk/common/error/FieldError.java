package org.example.tenatdesk.common.error;

/** One entry of the {@code errors} array in a validation error response. */
public record FieldError(String field, String message) {
}
