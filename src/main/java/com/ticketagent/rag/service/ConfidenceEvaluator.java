package com.ticketagent.rag.service;

import com.ticketagent.rag.dto.ConfidenceDetail;
import com.ticketagent.rag.dto.ConfidenceResult;
import com.ticketagent.rag.dto.VectorSearchResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 置信度评估器 — 三票否决制。
 *
 * 三票：
 * 1. 向量相似度票：最高相似度 < 阈值 → 否决
 * 2. 引用片段票：检索结果为空或无引用 → 否决
 * 3. LLM 自评票：LLM 输出 confidence=LOW → 否决
 *
 * 任意一票否决 → isLow=true → HANDOFF_REQUESTED
 * 全部通过 → isLow=false → ANSWERED_BY_AI
 *
 * 配置项：
 * - ticketagent.confidence.vector-similarity-threshold: 向量相似度阈值（默认 0.75）
 * - ticketagent.confidence.require-citation: 是否要求引用片段（默认 true）
 * - ticketagent.confidence.llm-self-eval-enabled: 是否启用 LLM 自评（默认 true）
 * - ticketagent.confidence.handoff-on-any-fail: 任一票否决即转人工（默认 true）
 */
@Service
public class ConfidenceEvaluator {

    private static final Logger log = LoggerFactory.getLogger(ConfidenceEvaluator.class);

    @Value("${ticketagent.confidence.vector-similarity-threshold:0.75}")
    private double vectorSimilarityThreshold;

    @Value("${ticketagent.confidence.require-citation:true}")
    private boolean requireCitation;

    @Value("${ticketagent.confidence.llm-self-eval-enabled:true}")
    private boolean llmSelfEvalEnabled;

    @Value("${ticketagent.confidence.handoff-on-any-fail:true}")
    private boolean handoffOnAnyFail;

    /**
     * 评估置信度。
     *
     * @param vectorResults   向量检索结果
     * @param llmConfidenceLabel LLM 自评标签（"HIGH" 或 "LOW"）
     * @param citationCount   LLM 答复中引用片段的数量
     * @return 置信度评估结果
     */
    public ConfidenceResult evaluate(List<VectorSearchResult> vectorResults,
                                     String llmConfidenceLabel,
                                     int citationCount) {
        // === 票 1: 向量相似度 ===
        List<VectorSearchResult> safeResults = vectorResults != null ? vectorResults : List.of();
        double maxSimilarity = safeResults.stream()
                .mapToDouble(VectorSearchResult::similarity)
                .max()
                .orElse(0.0);

        boolean vectorPassed = maxSimilarity >= vectorSimilarityThreshold;

        // === 票 2: 引用片段 ===
        boolean citationPassed = !requireCitation || citationCount > 0;
        // 附加条件：检索结果不能为空
        boolean hasResults = !safeResults.isEmpty();
        if (!hasResults) {
            citationPassed = false;
        }

        // === 票 3: LLM 自评 ===
        boolean llmSelfPassed = true;
        if (llmSelfEvalEnabled) {
            // null 或非 HIGH 均视为 LOW（保守处理）
            llmSelfPassed = "HIGH".equals(llmConfidenceLabel);
        }

        // === 综合判定 ===
        boolean allPassed = vectorPassed && citationPassed && llmSelfPassed;

        // 手-off-on-any-fail 模式：任一票否决即转人工
        // 如果关闭此模式，则需三票全部否决才转人工
        boolean isLow;
        if (handoffOnAnyFail) {
            isLow = !allPassed;
        } else {
            isLow = !vectorPassed && !citationPassed && !llmSelfPassed;
        }

        // 计算综合分数
        double score = calculateScore(vectorPassed, maxSimilarity,
                citationPassed, citationCount,
                llmSelfPassed, llmConfidenceLabel);

        String status = isLow ? "HANDOFF_REQUESTED" : "ANSWERED_BY_AI";

        // 构建详情
        ConfidenceDetail detail = new ConfidenceDetail(
                new ConfidenceDetail.VectorVote(vectorPassed, maxSimilarity, vectorSimilarityThreshold),
                new ConfidenceDetail.CitationVote(citationPassed, citationCount),
                new ConfidenceDetail.LlmVote(llmSelfPassed, llmConfidenceLabel)
        );

        log.debug("Confidence evaluation: score={}, isLow={}, vector={}, citation={}, llm={}",
                score, isLow, vectorPassed, citationPassed, llmSelfPassed);

        return new ConfidenceResult(score, detail, isLow, status);
    }

    /**
     * 计算综合置信度分数。
     * 简单加权：向量相似度 40% + 引用 30% + LLM 自评 30%
     */
    private double calculateScore(boolean vectorPassed, double maxSimilarity,
                                   boolean citationPassed, int citationCount,
                                   boolean llmSelfPassed, String llmLabel) {
        double vectorScore = vectorPassed ? maxSimilarity : maxSimilarity * 0.5;
        double citationScore = citationPassed ? Math.min(1.0, citationCount * 0.3) : 0.0;
        double llmScore = llmSelfPassed ? 1.0 : 0.0;

        return Math.round((vectorScore * 0.4 + citationScore * 0.3 + llmScore * 0.3) * 100.0) / 100.0;
    }
}
