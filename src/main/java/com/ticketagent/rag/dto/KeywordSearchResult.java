package com.ticketagent.rag.dto;

public record KeywordSearchResult(
        Long chunkId,
        Long documentId,
        String content,
        Integer chunkIndex,
        String matchedKeyword
) {
}
