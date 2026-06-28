package com.ticketagent.ticket;

/**
 * 工单状态枚举。
 *
 * 合法流转：
 * OPEN → ASSIGNED → IN_PROGRESS → RESOLVED → KNOWLEDGE_NOMINATED → CLOSED
 *                                          → CLOSED（坐席选择不沉淀）
 * OPEN → CLOSED（管理员直接关闭）
 */
public enum TicketStatus {

    OPEN,
    ASSIGNED,
    IN_PROGRESS,
    RESOLVED,
    KNOWLEDGE_NOMINATED,
    CLOSED
}
