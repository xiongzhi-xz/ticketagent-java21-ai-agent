package com.ticketagent.metrics.service;

import com.ticketagent.ask.entity.AskRecord;
import com.ticketagent.metrics.dto.DashboardData;
import com.ticketagent.metrics.dto.FailedQuestion;
import com.ticketagent.metrics.repository.AskRecordStatsRepository;
import com.ticketagent.metrics.repository.KnowledgeCandidateStatsRepository;
import com.ticketagent.ticket.repository.TicketRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 业务指标聚合服务 — 从数据库聚合查询看板数据。
 */
@Service
public class DashboardService {

    private final AskRecordStatsRepository askRecordStatsRepository;
    private final KnowledgeCandidateStatsRepository candidateStatsRepository;
    private final TicketRepository ticketRepository;

    public DashboardService(AskRecordStatsRepository askRecordStatsRepository,
                            KnowledgeCandidateStatsRepository candidateStatsRepository,
                            TicketRepository ticketRepository) {
        this.askRecordStatsRepository = askRecordStatsRepository;
        this.candidateStatsRepository = candidateStatsRepository;
        this.ticketRepository = ticketRepository;
    }

    /**
     * 获取看板聚合数据。
     */
    public DashboardData getDashboard() {
        // 提问统计
        Map<String, Long> askByStatus = askRecordStatsRepository.countByStatus()
                .stream()
                .collect(Collectors.toMap(
                        row -> (String) row[0],
                        row -> (Long) row[1]
                ));

        long totalQuestions = askByStatus.values().stream().mapToLong(Long::longValue).sum();
        long answeredByAi = askByStatus.getOrDefault("ANSWERED_BY_AI", 0L);
        long handoffRequested = askByStatus.getOrDefault("HANDOFF_REQUESTED", 0L)
                + askByStatus.getOrDefault("HUMAN_RESOLVED", 0L);

        BigDecimal ragHitRate = totalQuestions > 0
                ? BigDecimal.valueOf(answeredByAi * 100.0 / totalQuestions).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        BigDecimal handoffRate = totalQuestions > 0
                ? BigDecimal.valueOf(handoffRequested * 100.0 / totalQuestions).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        // Token 消耗
        Long tokenUsed = askRecordStatsRepository.sumTokenUsed();

        // 平均置信度
        Double avgConfidence = askRecordStatsRepository.avgConfidenceScore();
        BigDecimal avgConfidenceScore = avgConfidence != null
                ? BigDecimal.valueOf(avgConfidence).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        // 工单统计
        Map<String, Long> ticketByStatus = ticketRepository.countByStatus()
                .stream()
                .collect(Collectors.toMap(
                        row -> (String) row[0],
                        row -> (Long) row[1]
                ));

        long totalTickets = ticketByStatus.values().stream().mapToLong(Long::longValue).sum();
        long openTickets = ticketByStatus.getOrDefault("OPEN", 0L)
                + ticketByStatus.getOrDefault("ASSIGNED", 0L)
                + ticketByStatus.getOrDefault("IN_PROGRESS", 0L);
        long resolvedTickets = ticketByStatus.getOrDefault("RESOLVED", 0L)
                + ticketByStatus.getOrDefault("KNOWLEDGE_NOMINATED", 0L)
                + ticketByStatus.getOrDefault("CLOSED", 0L);

        // 知识候选统计
        Map<String, Long> candidateByStatus = candidateStatsRepository.countByStatus()
                .stream()
                .collect(Collectors.toMap(
                        row -> (String) row[0],
                        row -> (Long) row[1]
                ));

        long totalCandidates = candidateByStatus.values().stream().mapToLong(Long::longValue).sum();
        long pendingCandidates = candidateByStatus.getOrDefault("PENDING", 0L);
        long ingestedCandidates = candidateByStatus.getOrDefault("INGESTED", 0L);

        return new DashboardData(
                totalQuestions, answeredByAi, handoffRequested,
                ragHitRate, handoffRate,
                totalTickets, openTickets, resolvedTickets,
                totalCandidates, pendingCandidates, ingestedCandidates,
                tokenUsed != null ? tokenUsed : 0L,
                avgConfidenceScore
        );
    }

    /**
     * 获取转人工/低置信度问题 Top N。
     */
    public List<FailedQuestion> getFailedQuestions(int limit) {
        return askRecordStatsRepository.findFailedQuestionsTop()
                .stream()
                .limit(limit)
                .map(this::toFailedQuestion)
                .collect(Collectors.toList());
    }

    private FailedQuestion toFailedQuestion(AskRecord record) {
        return new FailedQuestion(
                record.getId(),
                record.getQuestion(),
                record.getCategory(),
                record.getConfidenceScore(),
                record.getCreatedAt() != null ? record.getCreatedAt().toString() : null
        );
    }
}
