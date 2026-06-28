package com.ticketagent.rag.service;

import com.ticketagent.kb.repository.KbChunkRepository;
import com.ticketagent.rag.dto.KeywordSearchResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KeywordSearchServiceTest {

    @Mock
    private KbChunkRepository chunkRepository;

    private KeywordSearchService keywordSearchService;

    @BeforeEach
    void setUp() throws Exception {
        keywordSearchService = new KeywordSearchService(chunkRepository);
        Field topKField = KeywordSearchService.class.getDeclaredField("defaultTopK");
        topKField.setAccessible(true);
        topKField.set(keywordSearchService, 5);
    }

    @Test
    void search_byKeyword_returnsMatchingChunks() {
        List<Object[]> mockRows = new ArrayList<>();
        mockRows.add(new Object[]{1L, 10L, "退款一般3-5个工作日到账", 0});
        mockRows.add(new Object[]{2L, 10L, "退款进度可在订单页面查看", 1});
        when(chunkRepository.findByKeywordIlike(eq("退款"), eq(5))).thenReturn(mockRows);

        List<KeywordSearchResult> results = keywordSearchService.search("退款");

        assertThat(results).hasSize(2);
        assertThat(results.get(0).chunkId()).isEqualTo(1L);
        assertThat(results.get(0).documentId()).isEqualTo(10L);
        assertThat(results.get(0).content()).isEqualTo("退款一般3-5个工作日到账");
        assertThat(results.get(0).matchedKeyword()).isEqualTo("退款");
    }

    @Test
    void search_withCategory_mergesCategoryResults() {
        List<Object[]> keywordRows = new ArrayList<>();
        keywordRows.add(new Object[]{1L, 10L, "发票开具需要提供纳税人识别号", 0});
        when(chunkRepository.findByKeywordIlike(eq("发票"), eq(5))).thenReturn(keywordRows);

        List<Object[]> categoryRows = new ArrayList<>();
        categoryRows.add(new Object[]{3L, 12L, "增值税电子普通发票", 2});
        when(chunkRepository.findByCategory(eq("发票"), eq(5))).thenReturn(categoryRows);

        List<KeywordSearchResult> results = keywordSearchService.search("发票", "发票", 5);

        assertThat(results).hasSize(2);
        assertThat(results.get(0).chunkId()).isEqualTo(1L);
        assertThat(results.get(1).chunkId()).isEqualTo(3L);
    }

    @Test
    void search_deduplicatesByChunkId() {
        List<Object[]> keywordRows = new ArrayList<>();
        keywordRows.add(new Object[]{1L, 10L, "退款一般3-5个工作日到账", 0});
        when(chunkRepository.findByKeywordIlike(eq("退款"), eq(5))).thenReturn(keywordRows);

        List<Object[]> categoryRows = new ArrayList<>();
        categoryRows.add(new Object[]{1L, 10L, "退款一般3-5个工作日到账", 0});
        when(chunkRepository.findByCategory(eq("退款"), eq(5))).thenReturn(categoryRows);

        List<KeywordSearchResult> results = keywordSearchService.search("退款", "退款", 5);

        assertThat(results).hasSize(1);
    }

    @Test
    void search_emptyQuestion_returnsEmpty() {
        List<KeywordSearchResult> results = keywordSearchService.search("的 了 吗");
        assertThat(results).isEmpty();
    }

    @Test
    void search_limitsToTopK() {
        List<Object[]> mockRows = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            mockRows.add(new Object[]{(long) i, 10L, "内容" + i, i});
        }
        when(chunkRepository.findByKeywordIlike(anyString(), eq(3))).thenReturn(mockRows);

        List<KeywordSearchResult> results = keywordSearchService.search("保修服务", null, 3);

        assertThat(results).hasSize(3);
    }

    @Test
    void extractKeywords_filtersStopWords() {
        List<String> keywords = keywordSearchService.extractKeywords("我 的 退款");
        assertThat(keywords).contains("退款");
        assertThat(keywords).doesNotContain("的");
    }

    @Test
    void extractKeywords_splitsOnPunctuation() {
        List<String> keywords = keywordSearchService.extractKeywords("发票 物流");
        assertThat(keywords).containsExactly("发票", "物流");
    }

    @Test
    void extractKeywords_ignoresShortTokens() {
        List<String> keywords = keywordSearchService.extractKeywords("a");
        assertThat(keywords).isEmpty();
    }
}
