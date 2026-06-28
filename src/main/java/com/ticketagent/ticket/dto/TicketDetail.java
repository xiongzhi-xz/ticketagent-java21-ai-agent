package com.ticketagent.ticket.dto;

/**
 * 工单详情响应 DTO。
 */
public record TicketDetail(
        Long id,
        Long askRecordId,
        String question,
        String category,
        String answer,
        Long assigneeId,
        String status,
        String priority,
        String resolution,
        java.time.LocalDateTime createdAt,
        java.time.LocalDateTime updatedAt,
        java.time.LocalDateTime resolvedAt,
        java.time.LocalDateTime closedAt
) {}
