package com.ticketagent.mq.message;

/**
 * 转人工消息 — 低置信度时发到 MQ，Consumer 异步创建工单。
 *
 * 幂等 Key: askRecordId（同一提问不重复创建工单）
 */
public record HandoffMessage(
        Long askRecordId,
        Long userId,
        String question,
        String category,
        String priority
) {}
