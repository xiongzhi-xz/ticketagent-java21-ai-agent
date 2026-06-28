package com.ticketagent.classify;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.prompt.Prompt;

import java.lang.reflect.Field;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ClassifyServiceTest {

    @Mock
    private ChatModel chatModel;

    private ClassifyService classifyService;

    @BeforeEach
    void setUp() throws Exception {
        classifyService = new ClassifyService(chatModel);
        Field llmEnabledField = ClassifyService.class.getDeclaredField("llmEnabled");
        llmEnabledField.setAccessible(true);
        llmEnabledField.set(classifyService, true);
    }

    // ========== 规则匹配优先 ==========

    @Test
    void classify_ruleMatch_returnsDirectly() {
        String result = classifyService.classify("退款多久到账");
        assertThat(result).isEqualTo("退款");
        verifyNoInteractions(chatModel);
    }

    @Test
    void classify_ruleMatchLogistics_noLlmCall() {
        String result = classifyService.classify("快递没更新");
        assertThat(result).isEqualTo("物流");
        verifyNoInteractions(chatModel);
    }

    @Test
    void classify_ruleMatchInvoice_noLlmCall() {
        String result = classifyService.classify("怎么开发票");
        assertThat(result).isEqualTo("发票");
        verifyNoInteractions(chatModel);
    }

    @Test
    void classify_ruleMatchWarranty_noLlmCall() {
        String result = classifyService.classify("保修期多久");
        assertThat(result).isEqualTo("保修");
        verifyNoInteractions(chatModel);
    }

    // ========== LLM 兜底 ==========

    @Test
    void classify_noRuleMatch_usesLlm() {
        AssistantMessage assistantMessage = new AssistantMessage("其他");
        Generation generation = new Generation(assistantMessage);
        ChatResponse chatResponse = new ChatResponse(List.of(generation));
        when(chatModel.call(any(Prompt.class))).thenReturn(chatResponse);

        String result = classifyService.classify("怎么修改密码");

        assertThat(result).isEqualTo("其他");
        verify(chatModel).call(any(Prompt.class));
    }

    @Test
    void classify_llmReturnsCategory_normalizes() {
        AssistantMessage assistantMessage = new AssistantMessage("关于退款");
        Generation generation = new Generation(assistantMessage);
        ChatResponse chatResponse = new ChatResponse(List.of(generation));
        when(chatModel.call(any(Prompt.class))).thenReturn(chatResponse);

        String result = classifyService.classify("问题不太明确的内容");

        assertThat(result).isEqualTo("退款");
    }

    @Test
    void classify_llmFailure_fallbackToOther() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("LLM down"));

        String result = classifyService.classify("怎么修改密码");

        assertThat(result).isEqualTo("其他");
    }

    // ========== LLM 分类关闭 ==========

    @Test
    void classify_llmDisabled_fallbackToOther() throws Exception {
        Field llmEnabledField = ClassifyService.class.getDeclaredField("llmEnabled");
        llmEnabledField.setAccessible(true);
        llmEnabledField.set(classifyService, false);

        String result = classifyService.classify("怎么修改密码");

        assertThat(result).isEqualTo("其他");
        verifyNoInteractions(chatModel);
    }

    // ========== normalizeCategory ==========

    @Test
    void normalizeCategory_exactMatch() {
        assertThat(classifyService.normalizeCategory("退款")).isEqualTo("退款");
        assertThat(classifyService.normalizeCategory("物流")).isEqualTo("物流");
        assertThat(classifyService.normalizeCategory("发票")).isEqualTo("发票");
        assertThat(classifyService.normalizeCategory("保修")).isEqualTo("保修");
    }

    @Test
    void normalizeCategory_containsCategory() {
        assertThat(classifyService.normalizeCategory("关于退款的问题")).isEqualTo("退款");
        assertThat(classifyService.normalizeCategory("物流相关")).isEqualTo("物流");
    }

    @Test
    void normalizeCategory_unknownCategory() {
        assertThat(classifyService.normalizeCategory("未知分类")).isEqualTo("其他");
    }

    @Test
    void normalizeCategory_nullOrBlank() {
        assertThat(classifyService.normalizeCategory(null)).isEqualTo("其他");
        assertThat(classifyService.normalizeCategory("")).isEqualTo("其他");
        assertThat(classifyService.normalizeCategory("   ")).isEqualTo("其他");
    }
}
