package com.ticketagent.kb.service;

import com.ticketagent.kb.service.ChunkService;
import com.ticketagent.kb.repository.KbChunkRepository;
import com.ticketagent.kb.repository.KbDocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class ChunkServiceTest {

    @Mock
    private KbChunkRepository chunkRepository;
    @Mock
    private KbDocumentRepository documentRepository;

    private ChunkService chunkService;

    @BeforeEach
    void setUp() {
        chunkService = new ChunkService(chunkRepository, documentRepository);
        ReflectionTestUtils.setField(chunkService, "maxTokensPerChunk", 500);
        ReflectionTestUtils.setField(chunkService, "overlapTokens", 50);
    }

    @Test
    void splitContent_null_returnsEmpty() {
        assertTrue(chunkService.splitContent(null).isEmpty());
    }

    @Test
    void splitContent_blank_returnsEmpty() {
        assertTrue(chunkService.splitContent("   ").isEmpty());
    }

    @Test
    void splitContent_singleShortParagraph() {
        List<String> result = chunkService.splitContent("这是一段简单的文本。");
        assertEquals(1, result.size());
        assertEquals("这是一段简单的文本。", result.get(0));
    }

    @Test
    void splitContent_multipleParagraphs_fitInOneChunk() {
        String content = "第一段。\n\n第二段。\n\n第三段。";
        List<String> result = chunkService.splitContent(content);
        assertEquals(1, result.size());
        assertTrue(result.get(0).contains("第一段。"));
        assertTrue(result.get(0).contains("第二段。"));
        assertTrue(result.get(0).contains("第三段。"));
    }

    @Test
    void splitContent_largeParagraphs_splitIntoMultipleChunks() {
        ReflectionTestUtils.setField(chunkService, "maxTokensPerChunk", 20);

        String content = "这是第一段比较长的文本内容。\n\n这是第二段比较长的文本内容。\n\n这是第三段比较长的文本内容。";
        List<String> result = chunkService.splitContent(content);
        assertTrue(result.size() > 1);
        for (String chunk : result) {
            assertFalse(chunk.isBlank());
        }
    }

    @Test
    void splitContent_longSingleParagraph_splitBySentence() {
        ReflectionTestUtils.setField(chunkService, "maxTokensPerChunk", 15);

        String content = "第一句话内容。第二句话内容。第三句话内容。第四句话内容。第五句话内容。";
        List<String> result = chunkService.splitContent(content);
        assertTrue(result.size() > 1);
    }

    @Test
    void estimateTokenCount_chineseText() {
        int count = chunkService.estimateTokenCount("你好世界");
        assertEquals(5, count); // 4 CJK chars + 1
    }

    @Test
    void estimateTokenCount_englishText() {
        int count = chunkService.estimateTokenCount("hello world test");
        // 14 non-whitespace chars / 4 + 1 = 4
        assertTrue(count >= 4);
    }

    @Test
    void estimateTokenCount_mixedText() {
        int count = chunkService.estimateTokenCount("你好 hello");
        // 2 CJK + 5 non-ws/4 + 1 = 2 + 1 + 1 = 4
        assertTrue(count >= 3);
    }

    @Test
    void estimateTokenCount_empty() {
        assertEquals(0, chunkService.estimateTokenCount(""));
        assertEquals(0, chunkService.estimateTokenCount(null));
    }
}
