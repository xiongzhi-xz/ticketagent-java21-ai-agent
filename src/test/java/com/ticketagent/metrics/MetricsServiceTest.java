package com.ticketagent.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class MetricsServiceTest {

    private SimpleMeterRegistry registry;
    private MetricsService metricsService;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        metricsService = new MetricsService(registry);
    }

    // ========== 提问指标 ==========

    @Test
    void incrementAskAnswered_incrementsCounter() {
        metricsService.incrementAskAnswered();
        metricsService.incrementAskAnswered();

        double count = registry.counter("ticketagent_ask_total", "status", "answered").count();
        assertThat(count).isEqualTo(2.0);
    }

    @Test
    void incrementAskHandoff_incrementsCounter() {
        metricsService.incrementAskHandoff();

        double count = registry.counter("ticketagent_ask_total", "status", "handoff").count();
        assertThat(count).isEqualTo(1.0);
    }

    @Test
    void recordAskLatency_recordsTimer() {
        metricsService.recordAskLatency(500L);

        var timer = registry.timer("ticketagent_ask_latency_seconds");
        assertThat(timer.count()).isEqualTo(1);
        double totalMs = timer.totalTime(java.util.concurrent.TimeUnit.MILLISECONDS);
        assertThat(totalMs).isCloseTo(500.0, within(50.0));
    }

    @Test
    void recordSimilarityScore_accumulates() {
        metricsService.recordSimilarityScore(0.85);
        metricsService.recordSimilarityScore(0.92);

        double total = registry.counter("ticketagent_rag_similarity_score").count();
        assertThat(total).isCloseTo(1.77, within(0.01));
    }

    // ========== 工单指标 ==========

    @Test
    void incrementTicketOpen_incrementsCounter() {
        metricsService.incrementTicketOpen();

        double count = registry.counter("ticketagent_ticket_total", "status", "open").count();
        assertThat(count).isEqualTo(1.0);
    }

    @Test
    void incrementTicketResolved_incrementsCounter() {
        metricsService.incrementTicketResolved();

        double count = registry.counter("ticketagent_ticket_total", "status", "resolved").count();
        assertThat(count).isEqualTo(1.0);
    }

    @Test
    void incrementTicketClosed_incrementsCounter() {
        metricsService.incrementTicketClosed();

        double count = registry.counter("ticketagent_ticket_total", "status", "closed").count();
        assertThat(count).isEqualTo(1.0);
    }

    // ========== 知识入库指标 ==========

    @Test
    void incrementKnowledgeIngested_incrementsCounter() {
        metricsService.incrementKnowledgeIngested();
        metricsService.incrementKnowledgeIngested();

        double count = registry.counter("ticketagent_knowledge_ingested_total").count();
        assertThat(count).isEqualTo(2.0);
    }

    // ========== LLM 指标 ==========

    @Test
    void incrementTokenUsed_accumulatesTokens() {
        metricsService.incrementTokenUsed(100);
        metricsService.incrementTokenUsed(50);

        double total = registry.counter("ticketagent_llm_token_used_total").count();
        assertThat(total).isEqualTo(150.0);
    }

    // ========== 各指标互不干扰 ==========

    @Test
    void differentCountersAreIndependent() {
        metricsService.incrementAskAnswered();
        metricsService.incrementAskHandoff();
        metricsService.incrementTicketOpen();

        assertThat(registry.counter("ticketagent_ask_total", "status", "answered").count()).isEqualTo(1.0);
        assertThat(registry.counter("ticketagent_ask_total", "status", "handoff").count()).isEqualTo(1.0);
        assertThat(registry.counter("ticketagent_ticket_total", "status", "open").count()).isEqualTo(1.0);
        // resolved/closed 未调用，应为 0
        assertThat(registry.counter("ticketagent_ticket_total", "status", "resolved").count()).isEqualTo(0.0);
    }
}
