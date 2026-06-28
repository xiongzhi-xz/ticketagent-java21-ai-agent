package com.ticketagent.ask.service;

import com.ticketagent.ask.dto.AskRequest;
import com.ticketagent.ask.dto.AskResponse;
import com.ticketagent.ask.entity.AskRecord;
import com.ticketagent.ask.repository.AskRecordRepository;
import com.ticketagent.classify.ClassifyService;
import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.llm.LlmService;
import com.ticketagent.mq.message.HandoffMessage;
import com.ticketagent.mq.producer.HandoffProducer;
import com.ticketagent.metrics.MetricsService;
import com.ticketagent.rag.dto.ConfidenceDetail;
import com.ticketagent.rag.dto.ConfidenceResult;
import com.ticketagent.rag.dto.KeywordSearchResult;
import com.ticketagent.rag.dto.RagSearchResult;
import com.ticketagent.rag.dto.VectorSearchResult;
import com.ticketagent.rag.service.ConfidenceEvaluator;
import com.ticketagent.rag.service.KeywordSearchService;
import com.ticketagent.rag.service.RrfMergeService;
import com.ticketagent.rag.service.VectorSearchService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 提问主流程服务 — 串联 分类→检索→RRF→LLM→置信度→记录持久化。
 */
@Service
public class AskService {

    private static final Logger log = LoggerFactory.getLogger(AskService.class);
    private static final ObjectMapper objectMapper = new ObjectMapper();

    private final ClassifyService classifyService;
    private final VectorSearchService vectorSearchService;
    private final KeywordSearchService keywordSearchService;
    private final RrfMergeService rrfMergeService;
    private final LlmService llmService;
    private final ConfidenceEvaluator confidenceEvaluator;
    private final AskRecordRepository askRecordRepository;
    private final HandoffProducer handoffProducer;
    private final MetricsService metricsService;

    /** 是否启用 MQ 异步（可通过配置切换回同步模式） */
    @Value("${ticketagent.mq.handoff-async:true}")
    private boolean handoffAsync;

    public AskService(ClassifyService classifyService,
                      VectorSearchService vectorSearchService,
                      KeywordSearchService keywordSearchService,
                      RrfMergeService rrfMergeService,
                      LlmService llmService,
                      ConfidenceEvaluator confidenceEvaluator,
                      AskRecordRepository askRecordRepository,
                      HandoffProducer handoffProducer,
                      MetricsService metricsService) {
        this.classifyService = classifyService;
        this.vectorSearchService = vectorSearchService;
        this.keywordSearchService = keywordSearchService;
        this.rrfMergeService = rrfMergeService;
        this.llmService = llmService;
        this.confidenceEvaluator = confidenceEvaluator;
        this.askRecordRepository = askRecordRepository;
        this.handoffProducer = handoffProducer;
        this.metricsService = metricsService;
    }

    /**
     * 流式提问：返回 SSE token 流 + 在 doOnComplete 中持久化记录。
     *
     * @param userId   用户 ID
     * @param request  提问请求
     * @param emitter  SSE emitter（由 Controller 创建）
     * @return 流式文本片段
     */
    public Flux<String> streamAsk(Long userId, AskRequest request, SseEmitterHolder emitter) {
        String question = request.question();

        // 1. 问题分类
        String category = classifyService.classify(question);

        // 2. 创建提问记录
        AskRecord record = askRecordRepository.save(new AskRecord(userId, question));
        record.setCategory(category);
        final AskRecord savedRecord = askRecordRepository.save(record);

        Long recordId = savedRecord.getId();
        log.info("Ask started: recordId={}, userId={}, category={}", recordId, userId, category);

        // 3. 向量检索
        final List<VectorSearchResult> vectorResults = vectorSearchService.search(question);

        // 4. 关键词检索（带分类）
        List<KeywordSearchResult> keywordResults = keywordSearchService.search(question, category);

        // 5. RRF 合并
        List<RagSearchResult> merged = rrfMergeService.merge(vectorResults, keywordResults);

        // 6. 流式 LLM 调用 — 使用 final 变量供 lambda 使用
        final StringBuilder fullAnswer = new StringBuilder();

        return llmService.streamAsk(question, merged)
                .doOnNext(fullAnswer::append)
                .doOnComplete(() -> completeAsk(savedRecord, fullAnswer.toString(), vectorResults))
                .doOnError(e -> handleError(savedRecord, e));
    }

    /**
     * 非流式提问（用于测试和回退场景）。
     */
    @Transactional
    public AskResponse ask(Long userId, AskRequest request) {
        String question = request.question();

        // 1. 分类
        String category = classifyService.classify(question);

        // 2. 创建记录
        AskRecord record = new AskRecord(userId, question);
        record.setCategory(category);
        record = askRecordRepository.save(record);

        long startMs = System.currentTimeMillis();

        // 3. 检索
        List<VectorSearchResult> vectorResults = vectorSearchService.search(question);
        List<KeywordSearchResult> keywordResults = keywordSearchService.search(question, category);
        List<RagSearchResult> merged = rrfMergeService.merge(vectorResults, keywordResults);

        // 4. LLM 调用
        String rawAnswer = llmService.ask(question, merged);

        // 5. 完成处理
        long latencyMs = System.currentTimeMillis() - startMs;
        record.setLatencyMs((int) latencyMs);
        completeRecord(record, rawAnswer, vectorResults);

        return toResponse(record);
    }

    /**
     * 查询用户提问历史。
     */
    public List<AskResponse> getHistory(Long userId) {
        return askRecordRepository.findByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    /**
     * 查询单条提问详情。
     */
    public AskResponse getDetail(Long id) {
        AskRecord record = askRecordRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return toResponse(record);
    }

    // ========== 内部方法 ==========

    /**
     * 委托 LlmService 提取置信度标签（供 Controller 使用）。
     */
    public String extractConfidenceLabel(String answer) {
        return llmService.extractConfidenceLabel(answer);
    }

    /**
     * 委托 LlmService 提取引用片段序号（供 Controller 使用）。
     */
    public List<Integer> extractCitations(String answer) {
        return llmService.extractCitations(answer);
    }

    void completeRecord(AskRecord record, String rawAnswer, List<VectorSearchResult> vectorResults) {
        // 提取置信度和引用
        String confidenceLabel = llmService.extractConfidenceLabel(rawAnswer);
        String cleanAnswer = llmService.cleanAnswer(rawAnswer);
        List<Integer> citationIndices = llmService.extractCitations(rawAnswer);

        // 置信度评估
        ConfidenceResult confidence = confidenceEvaluator.evaluate(vectorResults, confidenceLabel, citationIndices.size());

        // 更新记录
        record.setAnswer(cleanAnswer);
        record.setConfidenceScore(BigDecimal.valueOf(confidence.score()));
        record.setStatus(confidence.status());

        try {
            record.setCitations(objectMapper.writeValueAsString(citationIndices));
            record.setConfidenceDetail(objectMapper.writeValueAsString(confidence.detail()));
        } catch (Exception e) {
            log.warn("Failed to serialize citations/confidence_detail", e);
        }

        askRecordRepository.save(record);

        log.info("Ask completed: recordId={}, status={}, confidence={}, citations={}",
                record.getId(), confidence.status(), confidenceLabel, citationIndices.size());

        // 埋点：提问计数/延迟/相似度
        if (confidence.isLow()) {
            metricsService.incrementAskHandoff();
        } else {
            metricsService.incrementAskAnswered();
        }
        if (record.getLatencyMs() != null) {
            metricsService.recordAskLatency(record.getLatencyMs());
        }
        if (!vectorResults.isEmpty()) {
            metricsService.recordSimilarityScore(vectorResults.get(0).similarity());
        }
        if (record.getTokenUsed() != null) {
            metricsService.incrementTokenUsed(record.getTokenUsed());
        }

        // 低置信度 → 通过 MQ 异步创建工单
        if (confidence.isLow()) {
            if (handoffAsync) {
                handoffProducer.send(new HandoffMessage(
                        record.getId(),
                        record.getUserId(),
                        record.getQuestion(),
                        record.getCategory(),
                        "MEDIUM"
                ));
                log.info("Handoff message sent to MQ: askRecordId={}", record.getId());
            }
            // 同步模式已由 HandoffConsumer 替代，如需同步可设置 ticketagent.mq.handoff-async=false + 注入 HandoffService
        }
    }

    private void completeAsk(AskRecord record, String rawAnswer, List<VectorSearchResult> vectorResults) {
        try {
            completeRecord(record, rawAnswer, vectorResults);
        } catch (Exception e) {
            log.error("Failed to complete ask record: {}", record.getId(), e);
        }
    }

    private void handleError(AskRecord record, Throwable e) {
        record.setStatus("PENDING");
        askRecordRepository.save(record);
        log.error("Ask stream error for recordId={}", record.getId(), e);
    }

    private AskResponse toResponse(AskRecord record) {
        return new AskResponse(
                record.getId(),
                record.getQuestion(),
                record.getCategory(),
                record.getAnswer(),
                record.getCitations(),
                record.getConfidenceScore(),
                record.getConfidenceDetail(),
                record.getStatus(),
                record.getTokenUsed(),
                record.getLatencyMs(),
                record.getCreatedAt()
        );
    }

    /**
     * SSE emitter holder — 让 Controller 传入 emitter 供 Service 侧使用。
     * 目前 AskService 的流式调用由 Flux 驱动，emitter 在 Controller 层处理。
     * 此 holder 预留后续使用（如发送 meta/done 事件）。
     */
    public record SseEmitterHolder(Object emitter) {}
}
