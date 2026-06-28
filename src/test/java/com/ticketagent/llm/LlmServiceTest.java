package com.ticketagent.llm;

import com.ticketagent.rag.dto.RagSearchResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.messages.AssistantMessage;
import reactor.core.publisher.Flux;

import java.lang.reflect.Field;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LlmServiceTest {

    @Mock
    private ChatModel chatModel;

    private LlmService llmService;

    @BeforeEach
    void setUp() throws Exception {
        llmService = new LlmService(chatModel);
        Field timeoutField = LlmService.class.getDeclaredField("timeoutSeconds");
        timeoutField.setAccessible(true);
        timeoutField.set(llmService, 30);
        Field retriesField = LlmService.class.getDeclaredField("maxRetries");
        retriesField.setAccessible(true);
        retriesField.set(llmService, 2);
    }

    // ========== 非流式调用 ==========

    @Test
    void ask_withContexts_returnsAnswer() {
        List<RagSearchResult> contexts = List.of(
                new RagSearchResult(1L, 10L, "退款一般3-5个工作日到账", 0, 0.016, "vector")
        );

        AssistantMessage assistantMessage = new AssistantMessage(
                "退款一般3-5个工作日到账 [来源:1]\n\n[置信度:HIGH]");
        Generation generation = new Generation(assistantMessage);
        ChatResponse chatResponse = new ChatResponse(List.of(generation));

        when(chatModel.call(any(Prompt.class))).thenReturn(chatResponse);

        String result = llmService.ask("退款多久到账", contexts);

        assertThat(result).contains("退款一般3-5个工作日到账");
        verify(chatModel).call(any(Prompt.class));
    }

    @Test
    void ask_emptyContexts_stillCallsLlm() {
        AssistantMessage assistantMessage = new AssistantMessage(
                "根据现有知识无法给出准确答复\n\n[置信度:LOW]");
        Generation generation = new Generation(assistantMessage);
        ChatResponse chatResponse = new ChatResponse(List.of(generation));

        when(chatModel.call(any(Prompt.class))).thenReturn(chatResponse);

        String result = llmService.ask("未知问题", List.of());

        assertThat(result).contains("无法给出准确答复");
    }

    @Test
    void ask_retryOnFailure_thenSucceeds() {
        AssistantMessage assistantMessage = new AssistantMessage("答复内容\n\n[置信度:HIGH]");
        Generation generation = new Generation(assistantMessage);
        ChatResponse successResponse = new ChatResponse(List.of(generation));

        when(chatModel.call(any(Prompt.class)))
                .thenThrow(new RuntimeException("LLM error"))
                .thenThrow(new RuntimeException("LLM error again"))
                .thenReturn(successResponse);

        String result = llmService.ask("测试重试", List.of());

        assertThat(result).isEqualTo("答复内容\n\n[置信度:HIGH]");
        verify(chatModel, times(3)).call(any(Prompt.class));
    }

    @Test
    void ask_allRetriesFailed_throwsLlmUnavailable() {
        when(chatModel.call(any(Prompt.class)))
                .thenThrow(new RuntimeException("LLM down"));

        assertThatThrownBy(() -> llmService.ask("测试", List.of()))
                .isInstanceOf(com.ticketagent.common.BusinessException.class)
                .hasMessageContaining("AI 服务不可用");
    }

    // ========== 流式调用 ==========

    @Test
    void streamAsk_returnsTokenFlux() {
        List<RagSearchResult> contexts = List.of(
                new RagSearchResult(1L, 10L, "退款约3-5天到账", 0, 0.016, "vector")
        );

        ChatResponse chunk1 = new ChatResponse(List.of(
                new Generation(new AssistantMessage("退款"))));
        ChatResponse chunk2 = new ChatResponse(List.of(
                new Generation(new AssistantMessage("一般3-5天"))));
        ChatResponse chunk3 = new ChatResponse(List.of(
                new Generation(new AssistantMessage("到账 [来源:1]\n\n[置信度:HIGH]"))));

        when(chatModel.stream(any(Prompt.class)))
                .thenReturn(Flux.just(chunk1, chunk2, chunk3));

        List<String> tokens = llmService.streamAsk("退款多久到账", contexts)
                .collectList().block();

        assertThat(tokens).containsExactly("退款", "一般3-5天", "到账 [来源:1]\n\n[置信度:HIGH]");
    }

    @Test
    void streamAsk_emptyChunksFiltered() {
        ChatResponse emptyChunk = new ChatResponse(List.of(
                new Generation(new AssistantMessage(""))));
        ChatResponse validChunk = new ChatResponse(List.of(
                new Generation(new AssistantMessage("有效内容"))));

        when(chatModel.stream(any(Prompt.class)))
                .thenReturn(Flux.just(emptyChunk, validChunk));

        List<String> tokens = llmService.streamAsk("测试", List.of())
                .collectList().block();

        assertThat(tokens).containsExactly("有效内容");
    }

    // ========== 置信度提取 ==========

    @Test
    void extractConfidenceLabel_high() {
        String answer = "退款一般3-5天到账\n\n[置信度:HIGH]";
        assertThat(llmService.extractConfidenceLabel(answer)).isEqualTo("HIGH");
    }

    @Test
    void extractConfidenceLabel_low() {
        String answer = "根据现有知识无法回答\n\n[置信度:LOW]";
        assertThat(llmService.extractConfidenceLabel(answer)).isEqualTo("LOW");
    }

    @Test
    void extractConfidenceLabel_missing_defaultsToLow() {
        assertThat(llmService.extractConfidenceLabel("没有标签的答复")).isEqualTo("LOW");
    }

    @Test
    void extractConfidenceLabel_null_defaultsToLow() {
        assertThat(llmService.extractConfidenceLabel(null)).isEqualTo("LOW");
    }

    @Test
    void extractConfidenceLabel_blank_defaultsToLow() {
        assertThat(llmService.extractConfidenceLabel("  ")).isEqualTo("LOW");
    }

    // ========== 引用提取 ==========

    @Test
    void extractCitations_singleCitation() {
        String answer = "退款3-5天到账 [来源:1]";
        List<Integer> citations = llmService.extractCitations(answer);
        assertThat(citations).containsExactly(1);
    }

    @Test
    void extractCitations_multipleCitations() {
        String answer = "退款政策见 [来源:1]，物流规则见 [来源:3]";
        List<Integer> citations = llmService.extractCitations(answer);
        assertThat(citations).containsExactly(1, 3);
    }

    @Test
    void extractCitations_noCitation_returnsEmpty() {
        assertThat(llmService.extractCitations("没有任何引用")).isEmpty();
    }

    @Test
    void extractCitations_null_returnsEmpty() {
        assertThat(llmService.extractCitations(null)).isEmpty();
    }

    // ========== cleanAnswer ==========

    @Test
    void cleanAnswer_removesConfidenceLine() {
        String raw = "退款3-5天到账\n\n[置信度:HIGH]";
        assertThat(llmService.cleanAnswer(raw)).isEqualTo("退款3-5天到账");
    }

    @Test
    void cleanAnswer_noConfidenceLine_unchanged() {
        String raw = "正常答复内容";
        assertThat(llmService.cleanAnswer(raw)).isEqualTo("正常答复内容");
    }

    @Test
    void cleanAnswer_null_returnsEmpty() {
        assertThat(llmService.cleanAnswer(null)).isEmpty();
    }

    // ========== buildContextText ==========

    @Test
    void buildContextText_withResults() {
        List<RagSearchResult> contexts = List.of(
                new RagSearchResult(1L, 10L, "退款内容A", 0, 0.016, "vector"),
                new RagSearchResult(2L, 11L, "物流内容B", 1, 0.015, "keyword")
        );

        String result = llmService.buildContextText(contexts);

        assertThat(result).contains("[片段1]");
        assertThat(result).contains("退款内容A");
        assertThat(result).contains("[片段2]");
        assertThat(result).contains("物流内容B");
    }

    @Test
    void buildContextText_empty_returnsNoContext() {
        assertThat(llmService.buildContextText(List.of())).contains("无相关知识片段");
        assertThat(llmService.buildContextText(null)).contains("无相关知识片段");
    }
}
