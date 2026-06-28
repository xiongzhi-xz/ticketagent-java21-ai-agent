package com.ticketagent.llm;

/**
 * RAG Prompt 模板常量。
 * System Prompt 要求 LLM：
 * 1. 根据提供的知识片段回答用户问题
 * 2. 引用片段时标注 [来源:片段序号]
 * 3. 如果知识片段无法回答该问题，明确说明
 * 4. 末尾输出置信度自评标签
 */
public final class PromptTemplate {

    private PromptTemplate() {}

    public static final String SYSTEM_PROMPT = """
            你是 TicketAgent 智能客服助手。请根据以下知识片段回答用户问题。

            回答要求：
            1. 根据知识片段内容回答，不要编造信息
            2. 引用知识片段时标注 [来源:片段序号]，例如 [来源:1]
            3. 如果知识片段无法回答该问题，请明确说明"根据现有知识无法给出准确答复"
            4. 回答末尾另起一行，用以下格式自评置信度：
               [置信度:HIGH] — 知识片段充分覆盖了该问题
               [置信度:LOW]  — 知识片段不足以准确回答该问题
            5. 不要在自评行之外再解释置信度

            知识片段：
            {context}
            """;

    public static final String CITATION_REGEX = "\\[来源:(\\d+)\\]";
    public static final String CONFIDENCE_REGEX = "\\[置信度:(HIGH|LOW)\\]";
}
