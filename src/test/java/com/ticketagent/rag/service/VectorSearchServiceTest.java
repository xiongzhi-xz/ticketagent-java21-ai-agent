package com.ticketagent.rag.service;

import com.ticketagent.kb.repository.KbChunkRepository;
import com.ticketagent.kb.service.EmbeddingService;
import com.ticketagent.rag.dto.VectorSearchResult;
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
class VectorSearchServiceTest {

    @Mock
    private EmbeddingService embeddingService;

    @Mock
    private KbChunkRepository chunkRepository;

    private VectorSearchService vectorSearchService;

    @BeforeEach
    void setUp() throws Exception {
        vectorSearchService = new VectorSearchService(embeddingService, chunkRepository);
        Field topKField = VectorSearchService.class.getDeclaredField("defaultTopK");
        topKField.setAccessible(true);
        topKField.set(vectorSearchService, 5);
    }

    @Test
    void search_returnsResultsSortedBySimilarity() {
        float[] mockEmbedding = new float[]{0.1f, 0.2f, 0.3f};
        when(embeddingService.embedSingle("退款多久到账")).thenReturn(mockEmbedding);

        List<Object[]> mockRows = List.of(
                new Object[]{1L, 10L, "退款一般3-5个工作日到账", 0, 0.92},
                new Object[]{2L, 10L, "退款进度可在订单页面查看", 1, 0.85},
                new Object[]{3L, 11L, "物流一般3-5天送达", 0, 0.71}
        );
        when(chunkRepository.findTopKByCosineDistance(anyString(), eq(5))).thenReturn(mockRows);

        List<VectorSearchResult> results = vectorSearchService.search("退款多久到账");

        assertThat(results).hasSize(3);
        assertThat(results.get(0).chunkId()).isEqualTo(1L);
        assertThat(results.get(0).documentId()).isEqualTo(10L);
        assertThat(results.get(0).content()).isEqualTo("退款一般3-5个工作日到账");
        assertThat(results.get(0).similarity()).isEqualTo(0.92);
        assertThat(results.get(1).similarity()).isEqualTo(0.85);
        assertThat(results.get(2).similarity()).isEqualTo(0.71);

        verify(embeddingService).embedSingle("退款多久到账");
        verify(chunkRepository).findTopKByCosineDistance(anyString(), eq(5));
    }

    @Test
    void search_withCustomTopK() {
        float[] mockEmbedding = new float[]{0.1f, 0.2f};
        when(embeddingService.embedSingle("发票")).thenReturn(mockEmbedding);

        List<Object[]> mockRows = new java.util.ArrayList<>();
        mockRows.add(new Object[]{5L, 12L, "增值税普通发票", 0, 0.88});
        when(chunkRepository.findTopKByCosineDistance(anyString(), eq(3))).thenReturn(mockRows);

        List<VectorSearchResult> results = vectorSearchService.search("发票", 3);

        assertThat(results).hasSize(1);
        verify(chunkRepository).findTopKByCosineDistance(anyString(), eq(3));
    }

    @Test
    void search_emptyResults() {
        float[] mockEmbedding = new float[]{0.5f, 0.5f};
        when(embeddingService.embedSingle("不存在的问题")).thenReturn(mockEmbedding);
        when(chunkRepository.findTopKByCosineDistance(anyString(), eq(5))).thenReturn(List.of());

        List<VectorSearchResult> results = vectorSearchService.search("不存在的问题");

        assertThat(results).isEmpty();
    }

    @Test
    void searchByEmbedding_directlyUsesEmbedding() {
        float[] queryEmbedding = new float[]{0.1f, 0.2f, 0.3f};

        List<Object[]> mockRows = new java.util.ArrayList<>();
        mockRows.add(new Object[]{7L, 13L, "保修期内免费维修", 2, 0.90});
        when(chunkRepository.findTopKByCosineDistance(anyString(), eq(3))).thenReturn(mockRows);

        List<VectorSearchResult> results = vectorSearchService.searchByEmbedding(queryEmbedding, 3);

        assertThat(results).hasSize(1);
        assertThat(results.get(0).chunkId()).isEqualTo(7L);
        assertThat(results.get(0).similarity()).isEqualTo(0.90);
        verifyNoInteractions(embeddingService);
    }

    @Test
    void search_vectorStringFormat() {
        float[] mockEmbedding = new float[]{0.123f, 0.456f, 0.789f};
        when(embeddingService.embedSingle("test")).thenReturn(mockEmbedding);
        when(chunkRepository.findTopKByCosineDistance(argThat(s ->
                s.startsWith("[") && s.endsWith("]") && s.contains(",")
        ), eq(5))).thenReturn(List.of());

        vectorSearchService.search("test");

        verify(chunkRepository).findTopKByCosineDistance(argThat(s ->
                s.startsWith("[0.123") && s.endsWith("0.789]")
        ), eq(5));
    }
}
