package com.ticketagent.rag.service;

import com.ticketagent.rag.dto.ConfidenceResult;
import com.ticketagent.rag.dto.VectorSearchResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ConfidenceEvaluatorTest {

    private ConfidenceEvaluator evaluator;

    @BeforeEach
    void setUp() throws Exception {
        evaluator = new ConfidenceEvaluator();
        Field thresholdField = ConfidenceEvaluator.class.getDeclaredField("vectorSimilarityThreshold");
        thresholdField.setAccessible(true);
        thresholdField.set(evaluator, 0.75);
        Field requireCitationField = ConfidenceEvaluator.class.getDeclaredField("requireCitation");
        requireCitationField.setAccessible(true);
        requireCitationField.set(evaluator, true);
        Field llmSelfEvalField = ConfidenceEvaluator.class.getDeclaredField("llmSelfEvalEnabled");
        llmSelfEvalField.setAccessible(true);
        llmSelfEvalField.set(evaluator, true);
        Field handoffField = ConfidenceEvaluator.class.getDeclaredField("handoffOnAnyFail");
        handoffField.setAccessible(true);
        handoffField.set(evaluator, true);
    }

    // ========== 全部通过场景 ==========

    @Test
    void evaluate_allPass_highConfidence() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "退款3-5天", 0, 0.92),
                new VectorSearchResult(2L, 10L, "退款查看进度", 1, 0.85)
        );

        ConfidenceResult result = evaluator.evaluate(vectorResults, "HIGH", 2);

        assertThat(result.isLow()).isFalse();
        assertThat(result.status()).isEqualTo("ANSWERED_BY_AI");
        assertThat(result.score()).isGreaterThan(0.0);
    }

    // ========== 三票否决场景 ==========

    @Test
    void evaluate_vectorSimilarityTooLow_isLow() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "无关内容", 0, 0.40)
        );

        ConfidenceResult result = evaluator.evaluate(vectorResults, "HIGH", 1);

        assertThat(result.isLow()).isTrue();
        assertThat(result.status()).isEqualTo("HANDOFF_REQUESTED");
        assertThat(result.detail().vectorVote().passed()).isFalse();
        assertThat(result.detail().vectorVote().maxSimilarity()).isEqualTo(0.40);
        assertThat(result.detail().citationVote().passed()).isTrue();
        assertThat(result.detail().llmVote().passed()).isTrue();
    }

    @Test
    void evaluate_emptyVectorResults_isLow() {
        ConfidenceResult result = evaluator.evaluate(List.of(), "HIGH", 0);

        assertThat(result.isLow()).isTrue();
        assertThat(result.status()).isEqualTo("HANDOFF_REQUESTED");
        assertThat(result.detail().citationVote().passed()).isFalse();
    }

    @Test
    void evaluate_noCitations_isLow() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "退款3-5天", 0, 0.90)
        );

        ConfidenceResult result = evaluator.evaluate(vectorResults, "HIGH", 0);

        assertThat(result.isLow()).isTrue();
        assertThat(result.detail().citationVote().passed()).isFalse();
    }

    @Test
    void evaluate_llmSelfEvalLow_isLow() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "退款3-5天", 0, 0.90)
        );

        ConfidenceResult result = evaluator.evaluate(vectorResults, "LOW", 1);

        assertThat(result.isLow()).isTrue();
        assertThat(result.detail().llmVote().passed()).isFalse();
        assertThat(result.detail().llmVote().label()).isEqualTo("LOW");
    }

    // ========== 多票同时否决 ==========

    @Test
    void evaluate_allVotesFail_isLow() {
        ConfidenceResult result = evaluator.evaluate(List.of(), "LOW", 0);

        assertThat(result.isLow()).isTrue();
        assertThat(result.detail().vectorVote().passed()).isFalse();
        assertThat(result.detail().citationVote().passed()).isFalse();
        assertThat(result.detail().llmVote().passed()).isFalse();
    }

    @Test
    void evaluate_vectorAndLlmFail_isLow() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "无关", 0, 0.50)
        );

        ConfidenceResult result = evaluator.evaluate(vectorResults, "LOW", 1);

        assertThat(result.isLow()).isTrue();
        assertThat(result.detail().vectorVote().passed()).isFalse();
        assertThat(result.detail().llmVote().passed()).isFalse();
    }

    // ========== 阈值边界 ==========

    @Test
    void evaluate_similarityExactlyAtThreshold_passes() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "内容", 0, 0.75)
        );

        ConfidenceResult result = evaluator.evaluate(vectorResults, "HIGH", 1);

        assertThat(result.detail().vectorVote().passed()).isTrue();
        assertThat(result.isLow()).isFalse();
    }

    @Test
    void evaluate_similarityJustBelowThreshold_fails() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "内容", 0, 0.749)
        );

        ConfidenceResult result = evaluator.evaluate(vectorResults, "HIGH", 1);

        assertThat(result.detail().vectorVote().passed()).isFalse();
        assertThat(result.isLow()).isTrue();
    }

    // ========== handoffOnAnyFail = false 模式（三票全否决才转人工） ==========

    @Test
    void evaluate_handoffOnAnyFailFalse_singleVoteNotEnough() throws Exception {
        Field handoffField = ConfidenceEvaluator.class.getDeclaredField("handoffOnAnyFail");
        handoffField.setAccessible(true);
        handoffField.set(evaluator, false);

        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "内容", 0, 0.50)
        );

        ConfidenceResult result = evaluator.evaluate(vectorResults, "HIGH", 1);

        // 只有向量票否决，其他两票通过 → 不转人工
        assertThat(result.isLow()).isFalse();
        assertThat(result.status()).isEqualTo("ANSWERED_BY_AI");
    }

    @Test
    void evaluate_handoffOnAnyFailFalse_allThreeFail_isLow() throws Exception {
        Field handoffField = ConfidenceEvaluator.class.getDeclaredField("handoffOnAnyFail");
        handoffField.setAccessible(true);
        handoffField.set(evaluator, false);

        ConfidenceResult result = evaluator.evaluate(List.of(), "LOW", 0);

        assertThat(result.isLow()).isTrue();
        assertThat(result.status()).isEqualTo("HANDOFF_REQUESTED");
    }

    // ========== LLM 自评关闭 ==========

    @Test
    void evaluate_llmSelfEvalDisabled_llmAlwaysPasses() throws Exception {
        Field llmField = ConfidenceEvaluator.class.getDeclaredField("llmSelfEvalEnabled");
        llmField.setAccessible(true);
        llmField.set(evaluator, false);

        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "退款3-5天", 0, 0.90)
        );

        ConfidenceResult result = evaluator.evaluate(vectorResults, "LOW", 1);

        // LLM 自评关闭 → 即使 LLM 输出 LOW 也通过
        assertThat(result.detail().llmVote().passed()).isTrue();
        assertThat(result.isLow()).isFalse();
    }

    // ========== 引用检测关闭 ==========

    @Test
    void evaluate_requireCitationFalse_noCitationStillPasses() throws Exception {
        Field citationField = ConfidenceEvaluator.class.getDeclaredField("requireCitation");
        citationField.setAccessible(true);
        citationField.set(evaluator, false);

        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "退款3-5天", 0, 0.90)
        );

        ConfidenceResult result = evaluator.evaluate(vectorResults, "HIGH", 0);

        assertThat(result.detail().citationVote().passed()).isTrue();
        assertThat(result.isLow()).isFalse();
    }

    // ========== 分数计算 ==========

    @Test
    void evaluate_scoreRange() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "退款3-5天", 0, 0.92)
        );

        ConfidenceResult result = evaluator.evaluate(vectorResults, "HIGH", 2);

        assertThat(result.score()).isBetween(0.0, 1.0);
    }

    @Test
    void evaluate_allFail_scoreIsLow() {
        ConfidenceResult result = evaluator.evaluate(List.of(), "LOW", 0);

        assertThat(result.score()).isLessThan(0.5);
    }

    @Test
    void evaluate_allPass_scoreIsHigh() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "退款3-5天", 0, 0.95)
        );

        ConfidenceResult result = evaluator.evaluate(vectorResults, "HIGH", 3);

        assertThat(result.score()).isGreaterThan(0.7);
    }

    // ========== null 安全 ==========

    @Test
    void evaluate_nullVectorResults_treatedAsEmpty() {
        ConfidenceResult result = evaluator.evaluate(null, "HIGH", 0);

        assertThat(result.isLow()).isTrue();
    }

    @Test
    void evaluate_nullLlmLabel_defaultsToLow() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "内容", 0, 0.90)
        );

        ConfidenceResult result = evaluator.evaluate(vectorResults, null, 1);

        // null → 默认 LOW → LLM 票否决
        assertThat(result.detail().llmVote().passed()).isFalse();
        assertThat(result.isLow()).isTrue();
    }

    // ========== MEDIUM 标签行为（与 LOW 一致，非 HIGH 即否决） ==========

    @Test
    void evaluate_mediumLabel_treatedAsLow() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "退款3-5天", 0, 0.90)
        );

        ConfidenceResult result = evaluator.evaluate(vectorResults, "MEDIUM", 1);

        // MEDIUM 不等于 HIGH → LLM 票否决
        assertThat(result.detail().llmVote().passed()).isFalse();
        assertThat(result.detail().llmVote().label()).isEqualTo("MEDIUM");
        assertThat(result.isLow()).isTrue();
    }

    // ========== calculateScore 精确值验证 ==========

    @Test
    void evaluate_allPass_exactScoreCalculation() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "内容", 0, 0.90)
        );

        // vectorScore = 0.90, citationScore = min(1.0, 2*0.3) = 0.6, llmScore = 1.0
        // final = round((0.90*0.4 + 0.6*0.3 + 1.0*0.3) * 100) / 100
        //       = round((0.36 + 0.18 + 0.3) * 100) / 100 = round(84.0) / 100 = 0.84
        ConfidenceResult result = evaluator.evaluate(vectorResults, "HIGH", 2);

        assertThat(result.score()).isEqualTo(0.84);
    }

    @Test
    void evaluate_citationCountCappedAt4() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "内容", 0, 0.80)
        );

        // citationCount=5 → citationScore = min(1.0, 5*0.3) = min(1.0, 1.5) = 1.0
        // citationCount=4 → citationScore = min(1.0, 4*0.3) = min(1.0, 1.2) = 1.0
        ConfidenceResult result = evaluator.evaluate(vectorResults, "HIGH", 5);

        assertThat(result.detail().citationVote().passed()).isTrue();
        // 分数不超过 1.0
        assertThat(result.score()).isBetween(0.0, 1.0);
    }

    @Test
    void evaluate_vectorFailed_scoreHalved() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "内容", 0, 0.40)
        );

        // vectorPassed=false → vectorScore = 0.40 * 0.5 = 0.20
        // citationScore = min(1.0, 1*0.3) = 0.3, llmScore = 1.0
        // final = round((0.20*0.4 + 0.3*0.3 + 1.0*0.3) * 100) / 100
        //       = round((0.08 + 0.09 + 0.3) * 100) / 100 = round(47.0) / 100 = 0.47
        ConfidenceResult result = evaluator.evaluate(vectorResults, "HIGH", 1);

        // 向量票否决（0.40 < 0.75）但其他通过
        assertThat(result.detail().vectorVote().passed()).isFalse();
        assertThat(result.isLow()).isTrue();
        assertThat(result.score()).isEqualTo(0.47);
    }
}
