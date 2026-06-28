package com.ticketagent.rag.dto;

public record RagSearchResult(
        Long chunkId,
        Long documentId,
        String content,
        Integer chunkIndex,
        double rrfScore,
        String source
) {
}
