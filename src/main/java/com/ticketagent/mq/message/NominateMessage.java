package com.ticketagent.mq.message;

/**
 * 知识提名消息 — 工单解决后发到 MQ，Consumer 异步生成知识候选。
 *
 * 幂等 Key: ticketId（同一工单不重复生成候选）
 */
public record NominateMessage(
        Long ticketId,
        Long askRecordId,
        String question,
        String resolution
) {}
