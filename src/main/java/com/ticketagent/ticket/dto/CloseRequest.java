package com.ticketagent.ticket.dto;

/**
 * 关闭工单请求 DTO（可选参数：是否沉淀知识）。
 */
public record CloseRequest(
        boolean nominateKnowledge
) {}
