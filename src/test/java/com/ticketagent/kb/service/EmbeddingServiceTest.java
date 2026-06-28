package com.ticketagent.kb.service;

import com.ticketagent.common.BusinessException;
import com.ticketagent.kb.entity.KbChunk;
import com.ticketagent.kb.repository.KbChunkRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmbeddingServiceTest {

    @Mock
    private EmbeddingModel embeddingModel;
    @Mock
    private KbChunkRepository chunkRepository;

    private EmbeddingService embeddingService;

    @BeforeEach
    void setUp() {
        embeddingService = new EmbeddingService(embeddingModel, chunkRepository);
    }

    @Test
    void embedDocument_noChunks_returnsZero() {
        when(chunkRepository.findByDocumentIdOrderByChunkIndex(1L)).thenReturn(List.of());
        assertEquals(0, embeddingService.embedDocument(1L));
        verify(embeddingModel, never()).call(any(EmbeddingRequest.class));
    }

    @Test
    void embedDocument_withChunks_callsEmbeddingAndUpdates() {
        KbChunk chunk1 = new KbChunk();
        chunk1.setId(10L);
        chunk1.setDocumentId(1L);
        chunk1.setContent("退款流程说明");
        chunk1.setChunkIndex(0);

        KbChunk chunk2 = new KbChunk();
        chunk2.setId(11L);
        chunk2.setDocumentId(1L);
        chunk2.setContent("发票开具指南");
        chunk2.setChunkIndex(1);

        when(chunkRepository.findByDocumentIdOrderByChunkIndex(1L)).thenReturn(List.of(chunk1, chunk2));

        float[] vec1 = new float[]{0.1f, 0.2f, 0.3f};
        float[] vec2 = new float[]{0.4f, 0.5f, 0.6f};
        EmbeddingResponse response = new EmbeddingResponse(List.of(
                new Embedding(vec1, 0),
                new Embedding(vec2, 1)
        ));
        when(embeddingModel.call(any(EmbeddingRequest.class))).thenReturn(response);

        int count = embeddingService.embedDocument(1L);

        assertEquals(2, count);
        verify(chunkRepository).updateEmbedding(eq(10L), anyString());
        verify(chunkRepository).updateEmbedding(eq(11L), anyString());
    }

    @Test
    void embedSingle_success() {
        float[] vec = new float[]{0.1f, 0.2f, 0.3f};
        EmbeddingResponse response = new EmbeddingResponse(List.of(new Embedding(vec, 0)));
        when(embeddingModel.call(any(EmbeddingRequest.class))).thenReturn(response);

        float[] result = embeddingService.embedSingle("测试文本");
        assertArrayEquals(vec, result);
    }

    @Test
    void embedSingle_failure_throwsBusinessException() {
        when(embeddingModel.call(any(EmbeddingRequest.class))).thenThrow(new RuntimeException("API error"));
        assertThrows(BusinessException.class, () -> embeddingService.embedSingle("测试文本"));
    }

    @Test
    void batchEmbed_success() {
        float[] vec1 = new float[]{0.1f, 0.2f};
        float[] vec2 = new float[]{0.3f, 0.4f};
        EmbeddingResponse response = new EmbeddingResponse(List.of(
                new Embedding(vec1, 0),
                new Embedding(vec2, 1)
        ));
        when(embeddingModel.call(any(EmbeddingRequest.class))).thenReturn(response);

        List<float[]> result = embeddingService.batchEmbed(List.of("text1", "text2"));
        assertEquals(2, result.size());
        assertArrayEquals(vec1, result.get(0));
        assertArrayEquals(vec2, result.get(1));
    }

    @Test
    void batchEmbed_failure_throwsBusinessException() {
        when(embeddingModel.call(any(EmbeddingRequest.class))).thenThrow(new RuntimeException("timeout"));
        assertThrows(BusinessException.class, () -> embeddingService.batchEmbed(List.of("text")));
    }

    @Test
    void toVectorString_formatsCorrectly() {
        float[] vec = new float[]{0.1f, 0.2f, 0.3f};
        String result = embeddingService.toVectorString(vec);
        assertEquals("[0.1,0.2,0.3]", result);
    }

    @Test
    void toVectorString_emptyVector() {
        float[] vec = new float[]{};
        String result = embeddingService.toVectorString(vec);
        assertEquals("[]", result);
    }
}
