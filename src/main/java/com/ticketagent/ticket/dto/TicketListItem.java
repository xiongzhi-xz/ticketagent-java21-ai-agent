package com.ticketagent.ticket.dto;

/**
 * 工单列表项响应 DTO。
 */
public record TicketListItem(
        Long id,
        Long askRecordId,
        String question,
        String category,
        Long assigneeId,
        String status,
        String priority,
        String resolution,
        java.time.LocalDateTime createdAt,
        java.time.LocalDateTime updatedAt,
        java.time.LocalDateTime resolvedAt
) {}
