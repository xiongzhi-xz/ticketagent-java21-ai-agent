package com.ticketagent.metrics.service;

import com.ticketagent.ask.entity.AskRecord;
import com.ticketagent.metrics.dto.DashboardData;
import com.ticketagent.metrics.dto.FailedQuestion;
import com.ticketagent.metrics.repository.AskRecordStatsRepository;
import com.ticketagent.metrics.repository.KnowledgeCandidateStatsRepository;
import com.ticketagent.ticket.repository.TicketRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    @Mock private AskRecordStatsRepository askRecordStatsRepository;
    @Mock private KnowledgeCandidateStatsRepository candidateStatsRepository;
    @Mock private TicketRepository ticketRepository;

    private DashboardService dashboardService;

    @BeforeEach
    void setUp() {
        dashboardService = new DashboardService(askRecordStatsRepository, candidateStatsRepository, ticketRepository);
    }

    @Test
    void getDashboard_withData_returnsCorrectRates() {
        when(askRecordStatsRepository.countByStatus()).thenReturn(List.of(
                new Object[]{"ANSWERED_BY_AI", 60L},
                new Object[]{"HANDOFF_REQUESTED", 30L},
                new Object[]{"HUMAN_RESOLVED", 10L}
        ));
        when(askRecordStatsRepository.sumTokenUsed()).thenReturn(15000L);
        when(askRecordStatsRepository.avgConfidenceScore()).thenReturn(0.72);
        when(ticketRepository.countByStatus()).thenReturn(List.of(
                new Object[]{"OPEN", 5L},
                new Object[]{"RESOLVED", 20L},
                new Object[]{"CLOSED", 15L}
        ));
        when(candidateStatsRepository.countByStatus()).thenReturn(List.of(
                new Object[]{"PENDING", 3L},
                new Object[]{"INGESTED", 8L}
        ));

        DashboardData data = dashboardService.getDashboard();

        assertThat(data.totalQuestions()).isEqualTo(100L);
        assertThat(data.answeredByAi()).isEqualTo(60L);
        assertThat(data.handoffRequested()).isEqualTo(40L); // 30 + 10
        assertThat(data.ragHitRate()).isEqualByComparingTo(BigDecimal.valueOf(60.00));
        assertThat(data.handoffRate()).isEqualByComparingTo(BigDecimal.valueOf(40.00));
        assertThat(data.totalTokenUsed()).isEqualTo(15000L);
        assertThat(data.avgConfidenceScore()).isEqualByComparingTo(BigDecimal.valueOf(0.72));
        assertThat(data.totalTickets()).isEqualTo(40L);
        assertThat(data.openTickets()).isEqualTo(5L);
        assertThat(data.resolvedTickets()).isEqualTo(35L); // 20 + 15
        assertThat(data.totalCandidates()).isEqualTo(11L);
        assertThat(data.pendingCandidates()).isEqualTo(3L);
        assertThat(data.ingestedCandidates()).isEqualTo(8L);
    }

    @Test
    void getDashboard_noData_returnsZeros() {
        when(askRecordStatsRepository.countByStatus()).thenReturn(List.of());
        when(askRecordStatsRepository.sumTokenUsed()).thenReturn(0L);
        when(askRecordStatsRepository.avgConfidenceScore()).thenReturn(0.0);
        when(ticketRepository.countByStatus()).thenReturn(List.of());
        when(candidateStatsRepository.countByStatus()).thenReturn(List.of());

        DashboardData data = dashboardService.getDashboard();

        assertThat(data.totalQuestions()).isEqualTo(0L);
        assertThat(data.ragHitRate()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(data.handoffRate()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void getFailedQuestions_returnsLowConfidenceQuestions() {
        AskRecord record = new AskRecord(1L, "订单异常");
        record.setId(1L);
        record.setCategory("其他");
        record.setConfidenceScore(new BigDecimal("0.15"));
        when(askRecordStatsRepository.findFailedQuestionsTop()).thenReturn(List.of(record));

        List<FailedQuestion> questions = dashboardService.getFailedQuestions(10);

        assertThat(questions).hasSize(1);
        assertThat(questions.get(0).question()).isEqualTo("订单异常");
        assertThat(questions.get(0).category()).isEqualTo("其他");
    }

    @Test
    void getFailedQuestions_respectsLimit() {
        AskRecord r1 = new AskRecord(1L, "Q1");
        r1.setId(1L);
        AskRecord r2 = new AskRecord(1L, "Q2");
        r2.setId(2L);
        AskRecord r3 = new AskRecord(1L, "Q3");
        r3.setId(3L);
        when(askRecordStatsRepository.findFailedQuestionsTop()).thenReturn(List.of(r1, r2, r3));

        List<FailedQuestion> questions = dashboardService.getFailedQuestions(2);
        assertThat(questions).hasSize(2);
    }
}
