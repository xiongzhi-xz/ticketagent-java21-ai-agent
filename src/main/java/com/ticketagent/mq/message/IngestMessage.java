package com.ticketagent.mq.message;

/**
 * 知识入库消息 — 审核通过后发到 MQ，Consumer 异步执行 Embedding 入库。
 *
 * 幂等 Key: candidateId（同一候选不重复入库）
 */
public record IngestMessage(
        Long candidateId
) {}
