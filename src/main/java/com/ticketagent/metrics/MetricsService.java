package com.ticketagent.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

/**
 * Micrometer 业务指标埋点 — 在关键节点记录 Counter / Timer / Gauge。
 *
 * Prometheus 指标名：
 * - ticketagent_ask_total{status="answered|handoff"}
 * - ticketagent_ask_latency_seconds
 * - ticketagent_rag_similarity_score
 * - ticketagent_ticket_total{status="open|resolved|closed"}
 * - ticketagent_knowledge_ingested_total
 * - ticketagent_llm_token_used_total
 */
@Component
public class MetricsService {

    private final Counter askAnsweredCounter;
    private final Counter askHandoffCounter;
    private final Timer askLatencyTimer;
    private final Counter ragSimilarityScoreCounter;
    private final Counter ticketOpenCounter;
    private final Counter ticketResolvedCounter;
    private final Counter ticketClosedCounter;
    private final Counter knowledgeIngestedCounter;
    private final Counter llmTokenUsedCounter;

    public MetricsService(MeterRegistry registry) {
        // 提问计数
        this.askAnsweredCounter = Counter.builder("ticketagent_ask_total")
                .tag("status", "answered")
                .description("Total questions answered by AI")
                .register(registry);

        this.askHandoffCounter = Counter.builder("ticketagent_ask_total")
                .tag("status", "handoff")
                .description("Total questions handed off to human")
                .register(registry);

        // 提问延迟
        this.askLatencyTimer = Timer.builder("ticketagent_ask_latency_seconds")
                .description("Ask request latency")
                .register(registry);

        // RAG 相似度评分（累计，用于计算平均值）
        this.ragSimilarityScoreCounter = Counter.builder("ticketagent_rag_similarity_score")
                .description("RAG similarity score accumulator")
                .register(registry);

        // 工单计数
        this.ticketOpenCounter = Counter.builder("ticketagent_ticket_total")
                .tag("status", "open")
                .description("Total tickets opened")
                .register(registry);

        this.ticketResolvedCounter = Counter.builder("ticketagent_ticket_total")
                .tag("status", "resolved")
                .description("Total tickets resolved")
                .register(registry);

        this.ticketClosedCounter = Counter.builder("ticketagent_ticket_total")
                .tag("status", "closed")
                .description("Total tickets closed")
                .register(registry);

        // 知识入库数
        this.knowledgeIngestedCounter = Counter.builder("ticketagent_knowledge_ingested_total")
                .description("Total knowledge candidates ingested")
                .register(registry);

        // LLM Token 使用量
        this.llmTokenUsedCounter = Counter.builder("ticketagent_llm_token_used_total")
                .description("Total LLM tokens used")
                .register(registry);
    }

    // ========== 提问指标 ==========

    /**
     * AI 直接答复计数 +1。
     */
    public void incrementAskAnswered() {
        askAnsweredCounter.increment();
    }

    /**
     * 转人工计数 +1。
     */
    public void incrementAskHandoff() {
        askHandoffCounter.increment();
    }

    /**
     * 记录提问延迟（毫秒）。
     */
    public void recordAskLatency(long latencyMs) {
        askLatencyTimer.record(java.time.Duration.ofMillis(latencyMs));
    }

    /**
     * 累加 RAG 相似度评分（用于计算平均）。
     */
    public void recordSimilarityScore(double score) {
        ragSimilarityScoreCounter.increment(score);
    }

    // ========== 工单指标 ==========

    /**
     * 新开工单计数 +1。
     */
    public void incrementTicketOpen() {
        ticketOpenCounter.increment();
    }

    /**
     * 工单解决计数 +1。
     */
    public void incrementTicketResolved() {
        ticketResolvedCounter.increment();
    }

    /**
     * 工单关闭计数 +1。
     */
    public void incrementTicketClosed() {
        ticketClosedCounter.increment();
    }

    // ========== 知识入库指标 ==========

    /**
     * 知识入库计数 +1。
     */
    public void incrementKnowledgeIngested() {
        knowledgeIngestedCounter.increment();
    }

    // ========== LLM 指标 ==========

    /**
     * 累加 LLM Token 使用量。
     */
    public void incrementTokenUsed(int tokens) {
        llmTokenUsedCounter.increment(tokens);
    }
}
