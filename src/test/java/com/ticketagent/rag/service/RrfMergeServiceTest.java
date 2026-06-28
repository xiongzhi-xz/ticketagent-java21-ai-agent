package com.ticketagent.rag.service;

import com.ticketagent.rag.dto.KeywordSearchResult;
import com.ticketagent.rag.dto.RagSearchResult;
import com.ticketagent.rag.dto.VectorSearchResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RrfMergeServiceTest {

    private RrfMergeService rrfMergeService;

    @BeforeEach
    void setUp() throws Exception {
        rrfMergeService = new RrfMergeService();
        Field topNField = RrfMergeService.class.getDeclaredField("defaultTopN");
        topNField.setAccessible(true);
        topNField.set(rrfMergeService, 3);
        Field rrfKField = RrfMergeService.class.getDeclaredField("rrfK");
        rrfKField.setAccessible(true);
        rrfKField.set(rrfMergeService, 60);
    }

    @Test
    void merge_combinesVectorAndKeyword_sortedByRrfScore() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "退款一般3-5个工作日到账", 0, 0.92),
                new VectorSearchResult(2L, 10L, "退款进度可在订单页面查看", 1, 0.85),
                new VectorSearchResult(3L, 11L, "物流一般3-5天送达", 0, 0.71)
        );

        List<KeywordSearchResult> keywordResults = List.of(
                new KeywordSearchResult(2L, 10L, "退款进度可在订单页面查看", 1, "退款"),
                new KeywordSearchResult(4L, 10L, "退款需要原支付方式返回", 3, "退款"),
                new KeywordSearchResult(1L, 10L, "退款一般3-5个工作日到账", 0, "退款")
        );

        List<RagSearchResult> results = rrfMergeService.merge(vectorResults, keywordResults);

        assertThat(results).hasSize(3);
        // chunkId=1 和 2 出现在两路中，RRF 分数更高
        assertThat(results.get(0).chunkId()).isIn(1L, 2L);
        assertThat(results.get(1).chunkId()).isIn(1L, 2L);
        assertThat(results.get(0).rrfScore()).isGreaterThan(results.get(1).rrfScore());
        assertThat(results.get(1).rrfScore()).isGreaterThan(results.get(2).rrfScore());
    }

    @Test
    void merge_duplicateChunkId_scoresAddUp() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "退款到账", 0, 0.9)
        );
        List<KeywordSearchResult> keywordResults = List.of(
                new KeywordSearchResult(1L, 10L, "退款到账", 0, "退款")
        );

        List<RagSearchResult> results = rrfMergeService.merge(vectorResults, keywordResults);

        assertThat(results).hasSize(1);
        // 1/(60+1) + 1/(60+1) = 2/61
        double expectedScore = 2.0 / 61;
        assertThat(results.get(0).rrfScore()).isCloseTo(expectedScore, org.assertj.core.data.Offset.offset(0.0001));
        assertThat(results.get(0).source()).isEqualTo("vector+keyword");
    }

    @Test
    void merge_onlyVector_returnsVectorOnly() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "内容A", 0, 0.9),
                new VectorSearchResult(2L, 11L, "内容B", 1, 0.8)
        );

        List<RagSearchResult> results = rrfMergeService.merge(vectorResults, List.of());

        assertThat(results).hasSize(2);
        assertThat(results.get(0).source()).isEqualTo("vector");
        assertThat(results.get(0).chunkId()).isEqualTo(1L);
    }

    @Test
    void merge_onlyKeyword_returnsKeywordOnly() {
        List<KeywordSearchResult> keywordResults = List.of(
                new KeywordSearchResult(5L, 12L, "发票内容", 0, "发票")
        );

        List<RagSearchResult> results = rrfMergeService.merge(List.of(), keywordResults);

        assertThat(results).hasSize(1);
        assertThat(results.get(0).source()).isEqualTo("keyword");
        assertThat(results.get(0).chunkId()).isEqualTo(5L);
    }

    @Test
    void merge_bothEmpty_returnsEmpty() {
        List<RagSearchResult> results = rrfMergeService.merge(List.of(), List.of());
        assertThat(results).isEmpty();
    }

    @Test
    void merge_limitsToTopN() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "A", 0, 0.9),
                new VectorSearchResult(2L, 10L, "B", 1, 0.8),
                new VectorSearchResult(3L, 10L, "C", 2, 0.7),
                new VectorSearchResult(4L, 10L, "D", 3, 0.6),
                new VectorSearchResult(5L, 10L, "E", 4, 0.5)
        );

        List<RagSearchResult> results = rrfMergeService.merge(vectorResults, List.of(), 3);

        assertThat(results).hasSize(3);
    }

    @Test
    void merge_rrfFormula_correctness() {
        // Verify RRF formula: score = 1/(k + rank + 1), k=60
        // rank 0 → 1/61, rank 1 → 1/62
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "first", 0, 0.95),
                new VectorSearchResult(2L, 10L, "second", 1, 0.80)
        );

        List<RagSearchResult> results = rrfMergeService.merge(vectorResults, List.of());

        assertThat(results.get(0).rrfScore()).isCloseTo(1.0 / 61, org.assertj.core.data.Offset.offset(0.0001));
        assertThat(results.get(1).rrfScore()).isCloseTo(1.0 / 62, org.assertj.core.data.Offset.offset(0.0001));
    }

    // ========== 同一 chunk 在两路不同排名 ==========

    @Test
    void merge_sameChunkDifferentRanks_scoresAccumulate() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "退款内容", 0, 0.95)  // rank 0
        );
        List<KeywordSearchResult> keywordResults = List.of(
                new KeywordSearchResult(1L, 10L, "退款内容", 0, "退款")  // rank 0
        );

        List<RagSearchResult> results = rrfMergeService.merge(vectorResults, keywordResults);

        assertThat(results).hasSize(1);
        // 两路都排 rank 0 → 2 * 1/61
        assertThat(results.get(0).rrfScore()).isCloseTo(2.0 / 61, org.assertj.core.data.Offset.offset(0.0001));
    }

    @Test
    void merge_sameChunkDifferentRanks_keywordAtHigherRank() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "内容A", 0, 0.90),  // rank 0
                new VectorSearchResult(2L, 10L, "内容B", 1, 0.80)   // rank 1
        );
        List<KeywordSearchResult> keywordResults = List.of(
                new KeywordSearchResult(2L, 10L, "内容B", 0, "退款"),  // rank 0 → 得分更高
                new KeywordSearchResult(1L, 10L, "内容A", 1, "退款")   // rank 1
        );

        List<RagSearchResult> results = rrfMergeService.merge(vectorResults, keywordResults);

        assertThat(results).hasSize(2);
        // chunk 1: 1/61 (vector rank 0) + 1/62 (keyword rank 1) ≈ 0.0322
        // chunk 2: 1/62 (vector rank 1) + 1/61 (keyword rank 0) ≈ 0.0322（相同）
        // 这里两个 chunk 的 RRF 分数完全相同，排序不确定但不影响合并正确性
        assertThat(results.get(0).source()).isEqualTo("vector+keyword");
        assertThat(results.get(1).source()).isEqualTo("vector+keyword");
    }

    // ========== null 输入安全 ==========

    @Test
    void merge_nullVectorResults_throwsNPE() {
        List<KeywordSearchResult> keywordResults = List.of(
                new KeywordSearchResult(5L, 12L, "发票内容", 0, "发票")
        );

        // 当前 RrfMergeService.merge 未做空防御，null 输入会 NPE
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> rrfMergeService.merge(null, keywordResults)
        ).isInstanceOf(NullPointerException.class);
    }

    @Test
    void merge_nullKeywordResults_throwsNPE() {
        List<VectorSearchResult> vectorResults = List.of(
                new VectorSearchResult(1L, 10L, "内容", 0, 0.9)
        );

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> rrfMergeService.merge(vectorResults, null)
        ).isInstanceOf(NullPointerException.class);
    }

    @Test
    void merge_bothNull_throwsNPE() {
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> rrfMergeService.merge(null, null)
        ).isInstanceOf(NullPointerException.class);
    }
}
