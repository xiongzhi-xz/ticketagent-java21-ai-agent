package com.ticketagent.kb.service;

import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.kb.entity.KbChunk;
import com.ticketagent.kb.repository.KbChunkRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class EmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);

    private final EmbeddingModel embeddingModel;
    private final KbChunkRepository chunkRepository;

    public EmbeddingService(@Qualifier("ollamaEmbeddingModel") EmbeddingModel embeddingModel, KbChunkRepository chunkRepository) {
        this.embeddingModel = embeddingModel;
        this.chunkRepository = chunkRepository;
    }

    @Transactional
    public int embedDocument(Long documentId) {
        List<KbChunk> chunks = chunkRepository.findByDocumentIdOrderByChunkIndex(documentId);
        if (chunks.isEmpty()) {
            return 0;
        }

        List<String> contents = chunks.stream()
                .map(KbChunk::getContent)
                .collect(Collectors.toList());

        List<float[]> embeddings = batchEmbed(contents);

        for (int i = 0; i < chunks.size(); i++) {
            String vectorStr = toVectorString(embeddings.get(i));
            chunkRepository.updateEmbedding(chunks.get(i).getId(), vectorStr);
        }

        log.info("Embedded {} chunks for document {}", chunks.size(), documentId);
        return chunks.size();
    }

    public float[] embedSingle(String text) {
        try {
            EmbeddingResponse response = embeddingModel.call(
                    new org.springframework.ai.embedding.EmbeddingRequest(
                            List.of(text), null));
            return response.getResults().get(0).getOutput();
        } catch (Exception e) {
            log.error("Embedding failed for text: {}", text.substring(0, Math.min(50, text.length())), e);
            throw new BusinessException(ErrorCode.EMBEDDING_FAILED);
        }
    }

    List<float[]> batchEmbed(List<String> texts) {
        try {
            EmbeddingResponse response = embeddingModel.call(
                    new org.springframework.ai.embedding.EmbeddingRequest(texts, null));
            return response.getResults().stream()
                    .map(r -> r.getOutput())
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.error("Batch embedding failed for {} texts", texts.size(), e);
            throw new BusinessException(ErrorCode.EMBEDDING_FAILED);
        }
    }

    String toVectorString(float[] vector) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(vector[i]);
        }
        sb.append("]");
        return sb.toString();
    }
}
