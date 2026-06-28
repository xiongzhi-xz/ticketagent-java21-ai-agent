package com.ticketagent.llm;

import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.rag.dto.RagSearchResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * LLM 调用封装：Prompt 组装 + 流式调用 + 置信度自评提取 + 引用提取。
 * 兼容 Spring AI 1.0.0-M4：使用 ChatModel.stream(Prompt) 返回 Flux<ChatResponse>。
 */
@Service
public class LlmService {

    private static final Logger log = LoggerFactory.getLogger(LlmService.class);

    private final ChatModel chatModel;

    @Value("${ticketagent.llm.timeout-seconds:30}")
    private int timeoutSeconds;

    @Value("${ticketagent.llm.max-retries:2}")
    private int maxRetries;

    public LlmService(@Qualifier("openAiChatModel") ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    /**
     * 流式调用 LLM，返回文本片段 Flux。
     * 每个 Flux 元素是 LLM 生成的一个文本片段（delta）。
     *
     * @param question  用户问题
     * @param contexts  RAG 检索结果（Top N 片段）
     * @return 流式文本片段
     */
    public Flux<String> streamAsk(String question, List<RagSearchResult> contexts) {
        String contextText = buildContextText(contexts);
        String systemContent = PromptTemplate.SYSTEM_PROMPT.replace("{context}", contextText);

        Prompt prompt = new Prompt(List.of(
                new SystemMessage(systemContent),
                new UserMessage(question)
        ));

        return chatModel.stream(prompt)
                .map(chatResponse -> {
                    if (chatResponse.getResult() != null
                            && chatResponse.getResult().getOutput() != null
                            && chatResponse.getResult().getOutput().getContent() != null) {
                        return chatResponse.getResult().getOutput().getContent();
                    }
                    return "";
                })
                .filter(text -> !text.isEmpty())
                .timeout(java.time.Duration.ofSeconds(timeoutSeconds))
                .doOnError(e -> log.error("LLM stream failed for question: {}",
                        question.substring(0, Math.min(30, question.length())), e))
                .onErrorResume(e -> Flux.just("[ERROR] AI 服务暂时不可用，请稍后重试"));
    }

    /**
     * 非流式调用 LLM，返回完整答复（用于测试和回退场景）。
     */
    public String ask(String question, List<RagSearchResult> contexts) {
        String contextText = buildContextText(contexts);
        String systemContent = PromptTemplate.SYSTEM_PROMPT.replace("{context}", contextText);

        Prompt prompt = new Prompt(List.of(
                new SystemMessage(systemContent),
                new UserMessage(question)
        ));

        int attempts = 0;
        Exception lastException = null;

        while (attempts <= maxRetries) {
            try {
                ChatResponse response = chatModel.call(prompt);
                if (response.getResult() != null
                        && response.getResult().getOutput() != null) {
                    return response.getResult().getOutput().getContent();
                }
                return "";
            } catch (Exception e) {
                attempts++;
                lastException = e;
                log.warn("LLM call attempt {} failed: {}", attempts, e.getMessage());
            }
        }

        throw new BusinessException(ErrorCode.LLM_UNAVAILABLE);
    }

    /**
     * 从答复文本中提取置信度自评标签。
     *
     * @param answer LLM 完整答复
     * @return "HIGH" 或 "LOW"，默认 "LOW"
     */
    public String extractConfidenceLabel(String answer) {
        if (answer == null || answer.isBlank()) {
            return "LOW";
        }
        Pattern pattern = Pattern.compile(PromptTemplate.CONFIDENCE_REGEX);
        Matcher matcher = pattern.matcher(answer);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return "LOW";
    }

    /**
     * 从答复文本中提取引用的片段序号。
     *
     * @param answer LLM 完整答复
     * @return 引用序号列表
     */
    public List<Integer> extractCitations(String answer) {
        List<Integer> citations = new ArrayList<>();
        if (answer == null || answer.isBlank()) {
            return citations;
        }
        Pattern pattern = Pattern.compile(PromptTemplate.CITATION_REGEX);
        Matcher matcher = pattern.matcher(answer);
        while (matcher.find()) {
            citations.add(Integer.parseInt(matcher.group(1)));
        }
        return citations;
    }

    /**
     * 从答复中去除置信度标签行，返回给用户的纯净答复。
     */
    public String cleanAnswer(String rawAnswer) {
        if (rawAnswer == null) {
            return "";
        }
        return rawAnswer.replaceAll("(?m)^\\s*\\[置信度:(HIGH|LOW)\\]\\s*$", "").trim();
    }

    /**
     * 组装知识片段上下文文本。
     * 格式：[片段1]\n内容\n\n[片段2]\n内容\n...
     */
    String buildContextText(List<RagSearchResult> contexts) {
        if (contexts == null || contexts.isEmpty()) {
            return "（无相关知识片段）";
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < contexts.size(); i++) {
            RagSearchResult result = contexts.get(i);
            sb.append("[片段").append(i + 1).append("]\n");
            sb.append(result.content()).append("\n\n");
        }
        return sb.toString().trim();
    }
}
