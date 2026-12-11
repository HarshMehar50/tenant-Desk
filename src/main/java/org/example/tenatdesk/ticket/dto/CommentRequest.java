package org.example.tenatdesk.ticket.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param internal true for an internal note (staff only, hidden from customers) */
public record CommentRequest(
        @NotBlank @Size(max = 20_000) String body,
        boolean internal) {
}
