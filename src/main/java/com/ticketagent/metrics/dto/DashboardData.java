package com.ticketagent.metrics.dto;

import java.math.BigDecimal;

/**
 * 业务看板数据 DTO。
 */
public record DashboardData(
        long totalQuestions,
        long answeredByAi,
        long handoffRequested,
        BigDecimal ragHitRate,
        BigDecimal handoffRate,
        long totalTickets,
        long openTickets,
        long resolvedTickets,
        long totalCandidates,
        long pendingCandidates,
        long ingestedCandidates,
        long totalTokenUsed,
        BigDecimal avgConfidenceScore
) {}
