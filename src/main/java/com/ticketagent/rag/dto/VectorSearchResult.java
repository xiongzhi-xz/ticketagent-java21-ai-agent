package com.ticketagent.rag.dto;

public record VectorSearchResult(
        Long chunkId,
        Long documentId,
        String content,
        Integer chunkIndex,
        double similarity
) {
}
