package com.ticketagent.kb.service;

import com.ticketagent.kb.entity.KbChunk;
import com.ticketagent.kb.entity.KbDocument;
import com.ticketagent.kb.repository.KbChunkRepository;
import com.ticketagent.kb.repository.KbDocumentRepository;
import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
public class ChunkService {

    private final KbChunkRepository chunkRepository;
    private final KbDocumentRepository documentRepository;

    @Value("${ticketagent.chunk.max-tokens:500}")
    private int maxTokensPerChunk;

    @Value("${ticketagent.chunk.overlap-tokens:50}")
    private int overlapTokens;

    public ChunkService(KbChunkRepository chunkRepository, KbDocumentRepository documentRepository) {
        this.chunkRepository = chunkRepository;
        this.documentRepository = documentRepository;
    }

    @Transactional
    public List<KbChunk> chunkDocument(Long documentId) {
        KbDocument document = documentRepository.findById(documentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND));

        chunkRepository.deleteByDocumentId(documentId);

        List<String> chunks = splitContent(document.getContent());

        List<KbChunk> result = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            KbChunk chunk = new KbChunk();
            chunk.setDocumentId(documentId);
            chunk.setContent(chunks.get(i));
            chunk.setChunkIndex(i);
            chunk.setTokenCount(estimateTokenCount(chunks.get(i)));
            result.add(chunkRepository.save(chunk));
        }
        return result;
    }

    public List<String> splitContent(String content) {
        if (content == null || content.isBlank()) {
            return List.of();
        }

        String[] paragraphs = content.split("\\n{2,}");

        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int currentTokens = 0;

        for (String paragraph : paragraphs) {
            String trimmed = paragraph.trim();
            if (trimmed.isEmpty()) continue;

            int paragraphTokens = estimateTokenCount(trimmed);

            if (paragraphTokens > maxTokensPerChunk) {
                if (currentTokens > 0) {
                    chunks.add(current.toString().trim());
                    current = new StringBuilder();
                    currentTokens = 0;
                }
                chunks.addAll(splitLongParagraph(trimmed));
                continue;
            }

            if (currentTokens + paragraphTokens > maxTokensPerChunk && currentTokens > 0) {
                chunks.add(current.toString().trim());
                current = new StringBuilder();
                currentTokens = 0;
            }

            if (current.length() > 0) {
                current.append("\n\n");
            }
            current.append(trimmed);
            currentTokens += paragraphTokens;
        }

        if (currentTokens > 0) {
            chunks.add(current.toString().trim());
        }

        return chunks;
    }

    private List<String> splitLongParagraph(String text) {
        List<String> chunks = new ArrayList<>();
        String[] sentences = text.split("(?<=[。！？.!?])");

        StringBuilder current = new StringBuilder();
        int currentTokens = 0;

        for (String sentence : sentences) {
            String trimmed = sentence.trim();
            if (trimmed.isEmpty()) continue;

            int sentenceTokens = estimateTokenCount(trimmed);

            if (currentTokens + sentenceTokens > maxTokensPerChunk && currentTokens > 0) {
                chunks.add(current.toString().trim());
                current = new StringBuilder();
                currentTokens = 0;
            }

            current.append(trimmed);
            currentTokens += sentenceTokens;
        }

        if (currentTokens > 0) {
            chunks.add(current.toString().trim());
        }

        return chunks;
    }

    int estimateTokenCount(String text) {
        if (text == null || text.isEmpty()) return 0;
        int cjkCount = 0;
        int otherCount = 0;
        for (char c : text.toCharArray()) {
            if (isCjk(c)) {
                cjkCount++;
            } else if (!Character.isWhitespace(c)) {
                otherCount++;
            }
        }
        return cjkCount + (otherCount / 4) + 1;
    }

    private boolean isCjk(char c) {
        Character.UnicodeBlock block = Character.UnicodeBlock.of(c);
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A
                || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_B
                || block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS
                || block == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION
                || block == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS;
    }
}
