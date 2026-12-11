package org.example.tenatdesk.ticket.dto;

import org.example.tenatdesk.ticket.TicketComment;
import org.example.tenatdesk.user.dto.UserSummary;

import java.time.Instant;
import java.util.UUID;

public record CommentResponse(UUID id, UserSummary author, String body, boolean internal, Instant createdAt) {

    public static CommentResponse from(TicketComment comment) {
        return new CommentResponse(
                comment.getId(),
                UserSummary.from(comment.getAuthor()),
                comment.getBody(),
                comment.isInternal(),
                comment.getCreatedAt());
    }
}
