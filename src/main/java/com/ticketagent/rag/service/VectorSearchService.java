package com.ticketagent.rag.service;

import com.ticketagent.kb.repository.KbChunkRepository;
import com.ticketagent.kb.service.EmbeddingService;
import com.ticketagent.rag.dto.VectorSearchResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class VectorSearchService {

    private static final Logger log = LoggerFactory.getLogger(VectorSearchService.class);

    private final EmbeddingService embeddingService;
    private final KbChunkRepository chunkRepository;

    @Value("${ticketagent.rag.vector-top-k:5}")
    private int defaultTopK;

    public VectorSearchService(EmbeddingService embeddingService, KbChunkRepository chunkRepository) {
        this.embeddingService = embeddingService;
        this.chunkRepository = chunkRepository;
    }

    public List<VectorSearchResult> search(String question) {
        return search(question, defaultTopK);
    }

    public List<VectorSearchResult> search(String question, int topK) {
        float[] queryEmbedding = embeddingService.embedSingle(question);
        String vectorStr = toVectorString(queryEmbedding);

        List<Object[]> rows = chunkRepository.findTopKByCosineDistance(vectorStr, topK);

        List<VectorSearchResult> results = rows.stream()
                .map(this::mapRow)
                .collect(Collectors.toList());

        log.debug("Vector search for '{}' returned {} results", truncate(question, 50), results.size());
        return results;
    }

    public List<VectorSearchResult> searchByEmbedding(float[] queryEmbedding, int topK) {
        String vectorStr = toVectorString(queryEmbedding);
        List<Object[]> rows = chunkRepository.findTopKByCosineDistance(vectorStr, topK);
        return rows.stream()
                .map(this::mapRow)
                .collect(Collectors.toList());
    }

    private VectorSearchResult mapRow(Object[] row) {
        Long chunkId = ((Number) row[0]).longValue();
        Long documentId = ((Number) row[1]).longValue();
        String content = (String) row[2];
        Integer chunkIndex = ((Number) row[3]).intValue();
        double similarity = ((Number) row[4]).doubleValue();
        return new VectorSearchResult(chunkId, documentId, content, chunkIndex, similarity);
    }

    private String toVectorString(float[] vector) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(vector[i]);
        }
        sb.append("]");
        return sb.toString();
    }

    private String truncate(String text, int maxLen) {
        return text.length() <= maxLen ? text : text.substring(0, maxLen) + "...";
    }
}
