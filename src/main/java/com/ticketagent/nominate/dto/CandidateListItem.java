package com.ticketagent.nominate.dto;

/**
 * 知识候选列表项 DTO。
 */
public record CandidateListItem(
        Long id,
        Long ticketId,
        String question,
        String status,
        String createdAt
) {}
