package com.ticketagent.ask.dto;

/**
 * SSE 事件 DTO — 用于 /api/ask 流式返回。
 *
 * 事件类型：
 * - "token"   — LLM 生成的文本片段
 * - "meta"    — 元信息（分类、引用、置信度）
 * - "done"    — 流式结束
 * - "error"   — 错误信息
 */
public record SseEvent(
        String event,
        String data
) {
    public static SseEvent token(String text) {
        return new SseEvent("token", text);
    }

    public static SseEvent meta(String json) {
        return new SseEvent("meta", json);
    }

    public static SseEvent done(String summary) {
        return new SseEvent("done", summary);
    }

    public static SseEvent error(String message) {
        return new SseEvent("error", message);
    }
}
