package com.ticketagent.classify;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 问题分类服务 — 规则优先 + LLM Few-shot 兜底。
 *
 * 1. 先用 ClassifyRules 关键词匹配
 * 2. 规则未命中 → LLM Few-shot 分类
 * 3. 分类结果用于写入 ask_record.category 和关键词检索路由
 */
@Service
public class ClassifyService {

    private static final Logger log = LoggerFactory.getLogger(ClassifyService.class);

    private static final String SYSTEM_PROMPT = """
            你是问题分类助手。请将用户问题分类到以下类别之一：
            退款、物流、发票、保修、其他

            只输出类别名称，不要输出其他内容。

            示例：
            用户：退款多久到账 → 退款
            用户：快递一直没更新 → 物流
            用户：怎么开发票 → 发票
            用户：保修期多久 → 保修
            用户：怎么修改密码 → 其他
            """;

    private final ChatModel chatModel;

    @Value("${ticketagent.classify.llm-enabled:true}")
    private boolean llmEnabled;

    public ClassifyService(@Qualifier("openAiChatModel") ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    /**
     * 对用户问题进行分类。
     *
     * @param question 用户问题
     * @return 分类标签
     */
    public String classify(String question) {
        // 1. 规则匹配
        String ruleResult = ClassifyRules.match(question);
        if (ruleResult != null) {
            log.debug("Classified by rule: question='{}' → {}", truncate(question, 30), ruleResult);
            return ruleResult;
        }

        // 2. LLM 兜底
        if (llmEnabled) {
            try {
                String llmResult = classifyByLlm(question);
                log.debug("Classified by LLM: question='{}' → {}", truncate(question, 30), llmResult);
                return normalizeCategory(llmResult);
            } catch (Exception e) {
                log.warn("LLM classify failed, fallback to '其他': {}", e.getMessage());
            }
        }

        return "其他";
    }

    private String classifyByLlm(String question) {
        Prompt prompt = new Prompt(List.of(
                new SystemMessage(SYSTEM_PROMPT),
                new UserMessage(question)
        ));

        ChatResponse response = chatModel.call(prompt);
        if (response.getResult() != null
                && response.getResult().getOutput() != null) {
            return response.getResult().getOutput().getContent().trim();
        }
        return "其他";
    }

    /**
     * 将 LLM 输出标准化为已知分类。
     * LLM 可能输出 "退款政策" 或 "关于退款" 等，需提取核心分类。
     */
    String normalizeCategory(String rawCategory) {
        if (rawCategory == null || rawCategory.isBlank()) {
            return "其他";
        }
        String trimmed = rawCategory.trim();
        for (String category : ClassifyRules.allCategories()) {
            if (trimmed.contains(category)) {
                return category;
            }
        }
        return "其他";
    }

    private String truncate(String text, int maxLen) {
        return text.length() <= maxLen ? text : text.substring(0, maxLen) + "...";
    }
}
