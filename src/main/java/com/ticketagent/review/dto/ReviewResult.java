package com.ticketagent.review.dto;

import java.time.LocalDateTime;

/**
 * 审核结果 DTO。
 */
public record ReviewResult(
        Long candidateId,
        String previousStatus,
        String currentStatus,
        Long reviewerId,
        LocalDateTime reviewedAt
) {}
