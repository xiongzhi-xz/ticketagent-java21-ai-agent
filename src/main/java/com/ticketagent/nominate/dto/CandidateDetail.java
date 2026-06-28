package com.ticketagent.nominate.dto;

import java.time.LocalDateTime;

/**
 * 知识候选详情 DTO。
 */
public record CandidateDetail(
        Long id,
        Long ticketId,
        String question,
        String answer,
        String status,
        Long reviewerId,
        LocalDateTime reviewedAt,
        LocalDateTime createdAt
) {}
