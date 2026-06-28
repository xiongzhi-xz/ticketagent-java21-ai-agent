package com.ticketagent.ask.service;

import com.ticketagent.ask.dto.AskRequest;
import com.ticketagent.ask.dto.AskResponse;
import com.ticketagent.ask.entity.AskRecord;
import com.ticketagent.ask.repository.AskRecordRepository;
import com.ticketagent.classify.ClassifyService;
import com.ticketagent.llm.LlmService;
import com.ticketagent.mq.message.HandoffMessage;
import com.ticketagent.mq.producer.HandoffProducer;
import com.ticketagent.metrics.MetricsService;
import com.ticketagent.rag.dto.KeywordSearchResult;
import com.ticketagent.rag.dto.RagSearchResult;
import com.ticketagent.rag.dto.VectorSearchResult;
import com.ticketagent.rag.service.ConfidenceEvaluator;
import com.ticketagent.rag.service.KeywordSearchService;
import com.ticketagent.rag.service.RrfMergeService;
import com.ticketagent.rag.service.VectorSearchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AskServiceTest {

    @Mock private ClassifyService classifyService;
    @Mock private VectorSearchService vectorSearchService;
    @Mock private KeywordSearchService keywordSearchService;
    @Mock private RrfMergeService rrfMergeService;
    @Mock private LlmService llmService;
    @Mock private ConfidenceEvaluator confidenceEvaluator;
    @Mock private AskRecordRepository askRecordRepository;
    @Mock private HandoffProducer handoffProducer;
    @Mock private MetricsService metricsService;

    private AskService askService;

    @BeforeEach
    void setUp() throws Exception {
        askService = new AskService(
                classifyService, vectorSearchService, keywordSearchService,
                rrfMergeService, llmService, confidenceEvaluator, askRecordRepository,
                handoffProducer, metricsService
        );
        // 设置 @Value 字段（纯 Mockito 测试不会注入 Spring @Value）
        setField(askService, "handoffAsync", true);
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    // ========== 非流式 ask 测试 ==========

    @Test
    void ask_fullPipeline_answeredByAI() {
        // 分类
        when(classifyService.classify("退款多久到账")).thenReturn("退款");

        // 持久化 — 返回带 ID 的 record
        AskRecord savedRecord = new AskRecord(1L, "退款多久到账");
        savedRecord.setId(1L);
        savedRecord.setCategory("退款");
        when(askRecordRepository.save(any(AskRecord.class))).thenReturn(savedRecord);

        // 向量检索
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "退款一般3-5个工作日到账", 0, 0.92)
        );
        when(vectorSearchService.search("退款多久到账")).thenReturn(vectorResults);

        // 关键词检索
        List<KeywordSearchResult> keywordResults = List.of(
                new KeywordSearchResult(1L, 10L, "退款一般3-5个工作日到账", 0, "退款")
        );
        when(keywordSearchService.search("退款多久到账", "退款")).thenReturn(keywordResults);

        // RRF 合并
        List<RagSearchResult> mergedResults = List.of(
                new RagSearchResult(1L, 10L, "退款一般3-5个工作日到账", 0, 0.032, "vector+keyword")
        );
        when(rrfMergeService.merge(vectorResults, keywordResults)).thenReturn(mergedResults);

        // LLM 调用
        when(llmService.ask(eq("退款多久到账"), anyList()))
                .thenReturn("退款一般3-5个工作日到账 [来源:1]\n[置信度:HIGH]");

        // LLM 辅助方法
        when(llmService.extractConfidenceLabel(anyString())).thenReturn("HIGH");
        when(llmService.cleanAnswer(anyString())).thenReturn("退款一般3-5个工作日到账 [来源:1]");
        when(llmService.extractCitations(anyString())).thenReturn(List.of(1));

        // 置信度评估
        com.ticketagent.rag.dto.ConfidenceResult confidenceResult =
                new com.ticketagent.rag.dto.ConfidenceResult(
                        0.85,
                        new com.ticketagent.rag.dto.ConfidenceDetail(
                                new com.ticketagent.rag.dto.ConfidenceDetail.VectorVote(true, 0.92, 0.75),
                                new com.ticketagent.rag.dto.ConfidenceDetail.CitationVote(true, 1),
                                new com.ticketagent.rag.dto.ConfidenceDetail.LlmVote(true, "HIGH")
                        ),
                        false,
                        "ANSWERED_BY_AI"
                );
        when(confidenceEvaluator.evaluate(anyList(), eq("HIGH"), eq(1))).thenReturn(confidenceResult);

        // 执行
        AskRequest request = new AskRequest("退款多久到账");
        AskResponse response = askService.ask(1L, request);

        // 验证
        assertThat(response).isNotNull();
        verify(classifyService).classify("退款多久到账");
        verify(vectorSearchService).search("退款多久到账");
        verify(keywordSearchService).search("退款多久到账", "退款");
        verify(rrfMergeService).merge(vectorResults, keywordResults);
        verify(llmService).ask(eq("退款多久到账"), anyList());
        verify(confidenceEvaluator).evaluate(anyList(), eq("HIGH"), eq(1));
        // 高置信度不转人工
        verify(handoffProducer, never()).send(any(HandoffMessage.class));
    }

    @Test
    void ask_lowConfidence_handoffRequested() {
        when(classifyService.classify("订单异常")).thenReturn("其他");

        AskRecord savedRecord = new AskRecord(1L, "订单异常");
        savedRecord.setId(2L);
        when(askRecordRepository.save(any(AskRecord.class))).thenReturn(savedRecord);

        when(vectorSearchService.search("订单异常")).thenReturn(List.of());
        when(keywordSearchService.search("订单异常", "其他")).thenReturn(List.of());
        when(rrfMergeService.merge(anyList(), anyList())).thenReturn(List.of());

        when(llmService.ask(eq("订单异常"), anyList()))
                .thenReturn("根据现有知识无法给出准确答复\n[置信度:LOW]");
        when(llmService.extractConfidenceLabel(anyString())).thenReturn("LOW");
        when(llmService.cleanAnswer(anyString())).thenReturn("根据现有知识无法给出准确答复");
        when(llmService.extractCitations(anyString())).thenReturn(List.of());

        com.ticketagent.rag.dto.ConfidenceResult lowConfidence =
                new com.ticketagent.rag.dto.ConfidenceResult(
                        0.15,
                        new com.ticketagent.rag.dto.ConfidenceDetail(
                                new com.ticketagent.rag.dto.ConfidenceDetail.VectorVote(false, 0.0, 0.75),
                                new com.ticketagent.rag.dto.ConfidenceDetail.CitationVote(false, 0),
                                new com.ticketagent.rag.dto.ConfidenceDetail.LlmVote(false, "LOW")
                        ),
                        true,
                        "HANDOFF_REQUESTED"
                );
        when(confidenceEvaluator.evaluate(anyList(), eq("LOW"), eq(0))).thenReturn(lowConfidence);

        AskRequest request = new AskRequest("订单异常");
        AskResponse response = askService.ask(1L, request);

        assertThat(response).isNotNull();
        verify(confidenceEvaluator).evaluate(anyList(), eq("LOW"), eq(0));
        // 低置信度 → 应通过 MQ 发送 handoff 消息
        verify(handoffProducer).send(any(HandoffMessage.class));
    }

    // ========== 辅助方法测试 ==========

    @Test
    void extractConfidenceLabel_delegatesToLlmService() {
        when(llmService.extractConfidenceLabel("answer")).thenReturn("HIGH");
        String result = askService.extractConfidenceLabel("answer");
        assertThat(result).isEqualTo("HIGH");
        verify(llmService).extractConfidenceLabel("answer");
    }

    @Test
    void extractCitations_delegatesToLlmService() {
        when(llmService.extractCitations("answer")).thenReturn(List.of(1, 2));
        List<Integer> result = askService.extractCitations("answer");
        assertThat(result).containsExactly(1, 2);
        verify(llmService).extractCitations("answer");
    }

    // ========== 历史记录测试 ==========

    @Test
    void getHistory_returnsMappedResponses() {
        AskRecord record = new AskRecord(1L, "退款问题");
        record.setId(1L);
        record.setCategory("退款");
        record.setAnswer("3-5天到账");
        record.setStatus("ANSWERED_BY_AI");
        when(askRecordRepository.findByUserIdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(record));

        List<AskResponse> history = askService.getHistory(1L);

        assertThat(history).hasSize(1);
        assertThat(history.get(0).question()).isEqualTo("退款问题");
        assertThat(history.get(0).category()).isEqualTo("退款");
    }

    @Test
    void getDetail_existingRecord_returnsResponse() {
        AskRecord record = new AskRecord(1L, "退款问题");
        record.setId(5L);
        when(askRecordRepository.findById(5L)).thenReturn(java.util.Optional.of(record));

        AskResponse response = askService.getDetail(5L);
        assertThat(response.question()).isEqualTo("退款问题");
    }

    @Test
    void getDetail_nonExistingRecord_throwsException() {
        when(askRecordRepository.findById(999L)).thenReturn(java.util.Optional.empty());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> askService.getDetail(999L))
                .isInstanceOf(com.ticketagent.common.BusinessException.class);
    }

    // ========== handoffAsync=false 路径 ==========

    @Test
    void ask_lowConfidence_handoffAsyncFalse_noMqMessage() throws Exception {
        setField(askService, "handoffAsync", false);

        when(classifyService.classify("订单异常")).thenReturn("其他");

        AskRecord savedRecord = new AskRecord(1L, "订单异常");
        savedRecord.setId(2L);
        when(askRecordRepository.save(any(AskRecord.class))).thenReturn(savedRecord);

        when(vectorSearchService.search("订单异常")).thenReturn(List.of());
        when(keywordSearchService.search("订单异常", "其他")).thenReturn(List.of());
        when(rrfMergeService.merge(anyList(), anyList())).thenReturn(List.of());

        when(llmService.ask(eq("订单异常"), anyList()))
                .thenReturn("无法答复\n[置信度:LOW]");
        when(llmService.extractConfidenceLabel(anyString())).thenReturn("LOW");
        when(llmService.cleanAnswer(anyString())).thenReturn("无法答复");
        when(llmService.extractCitations(anyString())).thenReturn(List.of());

        com.ticketagent.rag.dto.ConfidenceResult lowConfidence =
                new com.ticketagent.rag.dto.ConfidenceResult(
                        0.15,
                        new com.ticketagent.rag.dto.ConfidenceDetail(
                                new com.ticketagent.rag.dto.ConfidenceDetail.VectorVote(false, 0.0, 0.75),
                                new com.ticketagent.rag.dto.ConfidenceDetail.CitationVote(false, 0),
                                new com.ticketagent.rag.dto.ConfidenceDetail.LlmVote(false, "LOW")
                        ),
                        true,
                        "HANDOFF_REQUESTED"
                );
        when(confidenceEvaluator.evaluate(anyList(), eq("LOW"), eq(0))).thenReturn(lowConfidence);

        AskRequest request = new AskRequest("订单异常");
        AskResponse response = askService.ask(1L, request);

        assertThat(response).isNotNull();
        // handoffAsync=false → 不发 MQ 消息
        verify(handoffProducer, never()).send(any(com.ticketagent.mq.message.HandoffMessage.class));
    }

    // ========== MetricsService 交互验证 ==========

    @Test
    void ask_highConfidence_recordsMetrics() {
        when(classifyService.classify("退款多久到账")).thenReturn("退款");

        AskRecord savedRecord = new AskRecord(1L, "退款多久到账");
        savedRecord.setId(1L);
        savedRecord.setCategory("退款");
        when(askRecordRepository.save(any(AskRecord.class))).thenReturn(savedRecord);

        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "退款3-5天", 0, 0.92)
        );
        when(vectorSearchService.search("退款多久到账")).thenReturn(vectorResults);
        when(keywordSearchService.search("退款多久到账", "退款")).thenReturn(List.of());
        when(rrfMergeService.merge(anyList(), anyList())).thenReturn(List.of());

        when(llmService.ask(eq("退款多久到账"), anyList()))
                .thenReturn("退款3-5天到账 [来源:1]\n[置信度:HIGH]");
        when(llmService.extractConfidenceLabel(anyString())).thenReturn("HIGH");
        when(llmService.cleanAnswer(anyString())).thenReturn("退款3-5天到账 [来源:1]");
        when(llmService.extractCitations(anyString())).thenReturn(List.of(1));

        com.ticketagent.rag.dto.ConfidenceResult confidenceResult =
                new com.ticketagent.rag.dto.ConfidenceResult(
                        0.85,
                        new com.ticketagent.rag.dto.ConfidenceDetail(
                                new com.ticketagent.rag.dto.ConfidenceDetail.VectorVote(true, 0.92, 0.75),
                                new com.ticketagent.rag.dto.ConfidenceDetail.CitationVote(true, 1),
                                new com.ticketagent.rag.dto.ConfidenceDetail.LlmVote(true, "HIGH")
                        ),
                        false,
                        "ANSWERED_BY_AI"
                );
        when(confidenceEvaluator.evaluate(anyList(), eq("HIGH"), eq(1))).thenReturn(confidenceResult);

        askService.ask(1L, new AskRequest("退款多久到账"));

        // 验证高置信度场景下的指标记录
        verify(metricsService).incrementAskAnswered();
        verify(metricsService).recordAskLatency(anyLong());
        verify(metricsService).recordSimilarityScore(0.92);
    }
}
