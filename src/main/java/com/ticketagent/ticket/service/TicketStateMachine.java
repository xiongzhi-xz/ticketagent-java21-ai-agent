package com.ticketagent.ticket.service;

import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.ticket.TicketEventType;
import com.ticketagent.ticket.TicketStatus;
import com.ticketagent.ticket.entity.Ticket;
import com.ticketagent.ticket.entity.TicketEvent;
import com.ticketagent.ticket.repository.TicketEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 工单状态机 — 校验合法迁移 + 产生事件记录。
 *
 * 合法流转：
 *   OPEN               → ASSIGNED            （坐席认领）
 *   ASSIGNED           → IN_PROGRESS         （坐席开始处理）
 *   IN_PROGRESS        → RESOLVED            （坐席提交答复）
 *   RESOLVED           → KNOWLEDGE_NOMINATED  （选择沉淀知识）
 *   RESOLVED           → CLOSED              （选择不沉淀）
 *   KNOWLEDGE_NOMINATED → CLOSED             （知识候选已提交，关闭工单）
 *   OPEN               → CLOSED              （管理员直接关闭）
 */
@Service
public class TicketStateMachine {

    private static final Logger log = LoggerFactory.getLogger(TicketStateMachine.class);

    /** 合法迁移表：from → 允许的 to 集合 */
    private static final Map<TicketStatus, Set<TicketStatus>> TRANSITIONS = new EnumMap<>(Map.of(
            TicketStatus.OPEN,              EnumSet.of(TicketStatus.ASSIGNED, TicketStatus.CLOSED),
            TicketStatus.ASSIGNED,          EnumSet.of(TicketStatus.IN_PROGRESS),
            TicketStatus.IN_PROGRESS,       EnumSet.of(TicketStatus.RESOLVED),
            TicketStatus.RESOLVED,          EnumSet.of(TicketStatus.KNOWLEDGE_NOMINATED, TicketStatus.CLOSED),
            TicketStatus.KNOWLEDGE_NOMINATED, EnumSet.of(TicketStatus.CLOSED)
    ));

    private final TicketEventRepository ticketEventRepository;

    public TicketStateMachine(TicketEventRepository ticketEventRepository) {
        this.ticketEventRepository = ticketEventRepository;
    }

    /**
     * 执行状态迁移。
     *
     * @param ticket     目标工单
     * @param target     目标状态
     * @param operatorId 操作人 ID
     * @param detail     事件详情（JSON 字符串，可选）
     * @return 产生的事件记录
     * @throws BusinessException 如果迁移不合法
     */
    public TicketEvent transit(Ticket ticket, TicketStatus target, Long operatorId, String detail) {
        TicketStatus current = TicketStatus.valueOf(ticket.getStatus());

        validateTransition(current, target);

        // 更新工单状态
        ticket.setStatus(target.name());

        // 更新特殊时间戳
        if (target == TicketStatus.RESOLVED) {
            ticket.setResolvedAt(LocalDateTime.now());
        } else if (target == TicketStatus.CLOSED) {
            ticket.setClosedAt(LocalDateTime.now());
        }

        // 确定事件类型
        TicketEventType eventType = mapToEventType(target);

        // 产生事件记录
        TicketEvent event = new TicketEvent(ticket.getId(), eventType, operatorId, detail);
        ticketEventRepository.save(event);

        log.info("Ticket state transit: ticketId={} {} → {} by operator={}",
                ticket.getId(), current, target, operatorId);

        return event;
    }

    /**
     * 校验迁移是否合法（不修改状态，不产生事件）。
     *
     * @param current 当前状态
     * @param target  目标状态
     * @return true 如果合法
     */
    public boolean canTransit(TicketStatus current, TicketStatus target) {
        Set<TicketStatus> allowed = TRANSITIONS.get(current);
        return allowed != null && allowed.contains(target);
    }

    /**
     * 校验迁移合法性，不合法时抛出 BusinessException。
     */
    private void validateTransition(TicketStatus current, TicketStatus target) {
        if (!canTransit(current, target)) {
            log.warn("Invalid ticket transition: {} → {}", current, target);
            throw new BusinessException(ErrorCode.TICKET_STATE_INVALID,
                    String.format("工单状态不允许从 %s 迁移到 %s", current, target));
        }
    }

    /**
     * 状态 → 事件类型映射。
     */
    private TicketEventType mapToEventType(TicketStatus target) {
        return switch (target) {
            case ASSIGNED -> TicketEventType.ASSIGNED;
            case IN_PROGRESS -> TicketEventType.IN_PROGRESS;
            case RESOLVED -> TicketEventType.RESOLVED;
            case KNOWLEDGE_NOMINATED -> TicketEventType.KNOWLEDGE_NOMINATED;
            case CLOSED -> TicketEventType.CLOSED;
            default -> throw new IllegalStateException("Unexpected target status: " + target);
        };
    }
}
