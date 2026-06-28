package com.ticketagent.kb.dto;

import com.ticketagent.kb.entity.KbDocument;

import java.time.LocalDateTime;

public record KbDocumentResponse(
        Long id,
        String title,
        String content,
        String category,
        String status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static KbDocumentResponse from(KbDocument doc) {
        return new KbDocumentResponse(
                doc.getId(),
                doc.getTitle(),
                doc.getContent(),
                doc.getCategory(),
                doc.getStatus(),
                doc.getCreatedAt(),
                doc.getUpdatedAt()
        );
    }
}
