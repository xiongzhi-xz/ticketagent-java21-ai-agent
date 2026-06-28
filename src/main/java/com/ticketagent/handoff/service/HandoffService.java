package com.ticketagent.handoff.service;

import com.ticketagent.ask.entity.AskRecord;
import com.ticketagent.ask.repository.AskRecordRepository;
import com.ticketagent.ticket.TicketEventType;
import com.ticketagent.ticket.entity.Ticket;
import com.ticketagent.ticket.entity.TicketEvent;
import com.ticketagent.ticket.repository.TicketEventRepository;
import com.ticketagent.ticket.repository.TicketRepository;
import com.ticketagent.ticket.service.TicketStateMachine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 转人工服务 — 低置信度时同步创建工单。
 *
 * 流程：
 * 1. AskService 检测到置信度 LOW（status=HANDOFF_REQUESTED）
 * 2. 调用 HandoffService.createTicketForLowConfidence()
 * 3. 创建 Ticket（status=OPEN）+ TicketEvent（CREATED）
 * 4. 更新 AskRecord.status → HANDOFF_REQUESTED（已确认）
 */
@Service
public class HandoffService {

    private static final Logger log = LoggerFactory.getLogger(HandoffService.class);

    private final TicketRepository ticketRepository;
    private final TicketEventRepository ticketEventRepository;
    private final TicketStateMachine stateMachine;
    private final AskRecordRepository askRecordRepository;

    public HandoffService(TicketRepository ticketRepository,
                          TicketEventRepository ticketEventRepository,
                          TicketStateMachine stateMachine,
                          AskRecordRepository askRecordRepository) {
        this.ticketRepository = ticketRepository;
        this.ticketEventRepository = ticketEventRepository;
        this.stateMachine = stateMachine;
        this.askRecordRepository = askRecordRepository;
    }

    /**
     * 为低置信度提问创建工单。
     *
     * @param askRecord 提问记录（必须是低置信度）
     * @param priority  工单优先级（LOW/MEDIUM/HIGH），默认 MEDIUM
     * @return 创建的工单
     */
    @Transactional
    public Ticket createTicketForLowConfidence(AskRecord askRecord, String priority) {
        // 创建工单
        Ticket ticket = new Ticket(askRecord.getId(), priority != null ? priority : "MEDIUM");
        ticket = ticketRepository.save(ticket);

        // 产生 CREATED 事件
        TicketEvent createdEvent = new TicketEvent(
                ticket.getId(),
                TicketEventType.CREATED,
                null, // 系统自动创建，无操作人
                "{\"reason\":\"LOW_CONFIDENCE\",\"askRecordId\":" + askRecord.getId() + "}"
        );
        ticketEventRepository.save(createdEvent);

        // 确认 ask_record 状态为 HANDOFF_REQUESTED
        if (!"HANDOFF_REQUESTED".equals(askRecord.getStatus())) {
            askRecord.setStatus("HANDOFF_REQUESTED");
            askRecordRepository.save(askRecord);
        }

        log.info("Handoff ticket created: ticketId={}, askRecordId={}, priority={}",
                ticket.getId(), askRecord.getId(), ticket.getPriority());

        return ticket;
    }

    /**
     * 使用默认优先级 MEDIUM 创建工单。
     */
    @Transactional
    public Ticket createTicketForLowConfidence(AskRecord askRecord) {
        return createTicketForLowConfidence(askRecord, "MEDIUM");
    }
}
