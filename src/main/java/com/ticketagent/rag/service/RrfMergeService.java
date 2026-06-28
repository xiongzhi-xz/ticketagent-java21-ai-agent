package com.ticketagent.rag.service;

import com.ticketagent.rag.dto.KeywordSearchResult;
import com.ticketagent.rag.dto.RagSearchResult;
import com.ticketagent.rag.dto.VectorSearchResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class RrfMergeService {

    @Value("${ticketagent.rag.rrf-top-n:3}")
    private int defaultTopN;

    @Value("${ticketagent.rag.rrf-k:60}")
    private int rrfK;

    public List<RagSearchResult> merge(List<VectorSearchResult> vectorResults,
                                       List<KeywordSearchResult> keywordResults) {
        return merge(vectorResults, keywordResults, defaultTopN);
    }

    public List<RagSearchResult> merge(List<VectorSearchResult> vectorResults,
                                       List<KeywordSearchResult> keywordResults,
                                       int topN) {
        Map<Long, MergeEntry> entries = new LinkedHashMap<>();

        for (int rank = 0; rank < vectorResults.size(); rank++) {
            VectorSearchResult vr = vectorResults.get(rank);
            double score = 1.0 / (rrfK + rank + 1);
            entries.computeIfAbsent(vr.chunkId(), id -> new MergeEntry(vr.chunkId(), vr.documentId(), vr.content(), vr.chunkIndex()))
                    .addScore(score, "vector");
        }

        for (int rank = 0; rank < keywordResults.size(); rank++) {
            KeywordSearchResult kr = keywordResults.get(rank);
            double score = 1.0 / (rrfK + rank + 1);
            entries.computeIfAbsent(kr.chunkId(), id -> new MergeEntry(kr.chunkId(), kr.documentId(), kr.content(), kr.chunkIndex()))
                    .addScore(score, "keyword");
        }

        return entries.values().stream()
                .sorted(Comparator.comparingDouble(MergeEntry::totalScore).reversed())
                .limit(topN)
                .map(MergeEntry::toResult)
                .collect(Collectors.toList());
    }

    private static class MergeEntry {
        private final Long chunkId;
        private final Long documentId;
        private final String content;
        private final Integer chunkIndex;
        private double totalScore;
        private final List<String> sources = new ArrayList<>();

        MergeEntry(Long chunkId, Long documentId, String content, Integer chunkIndex) {
            this.chunkId = chunkId;
            this.documentId = documentId;
            this.content = content;
            this.chunkIndex = chunkIndex;
        }

        void addScore(double score, String source) {
            this.totalScore += score;
            if (!sources.contains(source)) {
                sources.add(source);
            }
        }

        double totalScore() {
            return totalScore;
        }

        RagSearchResult toResult() {
            String sourceStr = String.join("+", sources);
            return new RagSearchResult(chunkId, documentId, content, chunkIndex, totalScore, sourceStr);
        }
    }
}
