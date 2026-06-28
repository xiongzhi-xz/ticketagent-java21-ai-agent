package com.ticketagent.rag.service;

import com.ticketagent.kb.repository.KbChunkRepository;
import com.ticketagent.rag.dto.KeywordSearchResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class KeywordSearchService {

    private static final Logger log = LoggerFactory.getLogger(KeywordSearchService.class);

    private final KbChunkRepository chunkRepository;

    @Value("${ticketagent.rag.keyword-top-k:5}")
    private int defaultTopK;

    public KeywordSearchService(KbChunkRepository chunkRepository) {
        this.chunkRepository = chunkRepository;
    }

    public List<KeywordSearchResult> search(String question) {
        return search(question, null, defaultTopK);
    }

    public List<KeywordSearchResult> search(String question, String category) {
        return search(question, category, defaultTopK);
    }

    public List<KeywordSearchResult> search(String question, String category, int topK) {
        Map<Long, KeywordSearchResult> merged = new LinkedHashMap<>();

        List<String> keywords = extractKeywords(question);
        for (String keyword : keywords) {
            List<Object[]> rows = chunkRepository.findByKeywordIlike(keyword, topK);
            for (Object[] row : rows) {
                KeywordSearchResult result = mapRow(row, keyword);
                merged.putIfAbsent(result.chunkId(), result);
            }
        }

        if (category != null && !category.isBlank()) {
            List<Object[]> categoryRows = chunkRepository.findByCategory(category, topK);
            for (Object[] row : categoryRows) {
                KeywordSearchResult result = mapRow(row, category);
                merged.putIfAbsent(result.chunkId(), result);
            }
        }

        List<KeywordSearchResult> results = new ArrayList<>(merged.values());
        if (results.size() > topK) {
            results = results.subList(0, topK);
        }

        log.debug("Keyword search for '{}' (category={}) returned {} results",
                truncate(question, 50), category, results.size());
        return results;
    }

    List<String> extractKeywords(String question) {
        String cleaned = question.replaceAll("[？?！!。，,、\\s]+", " ").trim();

        String[] stopWords = {"的", "了", "吗", "呢", "吧", "啊", "是", "在", "有", "和",
                "我", "你", "他", "她", "它", "们", "这", "那", "什么", "怎么",
                "如何", "为什么", "可以", "能", "会", "要", "想", "请问", "请",
                "一下", "一个", "多久", "多少", "哪里", "哪个", "怎样"};

        List<String> keywords = new ArrayList<>();

        String[] segments = cleaned.split("\\s+");
        for (String segment : segments) {
            String s = segment.trim();
            boolean isStop = false;
            for (String stop : stopWords) {
                if (s.equals(stop)) {
                    isStop = true;
                    break;
                }
            }
            if (!isStop && s.length() >= 2) {
                keywords.add(s);
            }
        }

        if (keywords.isEmpty() && cleaned.length() >= 2) {
            keywords.add(cleaned);
        }

        return keywords;
    }

    private KeywordSearchResult mapRow(Object[] row, String matchedKeyword) {
        Long chunkId = ((Number) row[0]).longValue();
        Long documentId = ((Number) row[1]).longValue();
        String content = (String) row[2];
        Integer chunkIndex = ((Number) row[3]).intValue();
        return new KeywordSearchResult(chunkId, documentId, content, chunkIndex, matchedKeyword);
    }

    private String truncate(String text, int maxLen) {
        return text.length() <= maxLen ? text : text.substring(0, maxLen) + "...";
    }
}
