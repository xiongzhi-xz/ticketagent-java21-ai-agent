package com.ticketagent.ticket.service;

import com.ticketagent.ask.entity.AskRecord;
import com.ticketagent.ask.repository.AskRecordRepository;
import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.mq.message.NominateMessage;
import com.ticketagent.mq.producer.NominateProducer;
import com.ticketagent.metrics.MetricsService;
import com.ticketagent.ticket.TicketStatus;
import com.ticketagent.ticket.dto.CloseRequest;
import com.ticketagent.ticket.dto.ResolveRequest;
import com.ticketagent.ticket.dto.TicketDetail;
import com.ticketagent.ticket.dto.TicketListItem;
import com.ticketagent.ticket.entity.Ticket;
import com.ticketagent.ticket.entity.TicketEvent;
import com.ticketagent.ticket.repository.TicketEventRepository;
import com.ticketagent.ticket.repository.TicketRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 工单业务服务 — 认领、处理、提交答复、关闭、查询。
 */
@Service
public class TicketService {

    private static final Logger log = LoggerFactory.getLogger(TicketService.class);

    private final TicketRepository ticketRepository;
    private final TicketEventRepository ticketEventRepository;
    private final TicketStateMachine stateMachine;
    private final AskRecordRepository askRecordRepository;
    private final NominateProducer nominateProducer;
    private final MetricsService metricsService;

    /** 是否启用 MQ 异步提名（可通过配置切换回同步模式） */
    @Value("${ticketagent.mq.nominate-async:true}")
    private boolean nominateAsync;

    public TicketService(TicketRepository ticketRepository,
                         TicketEventRepository ticketEventRepository,
                         TicketStateMachine stateMachine,
                         AskRecordRepository askRecordRepository,
                         NominateProducer nominateProducer,
                         MetricsService metricsService) {
        this.ticketRepository = ticketRepository;
        this.ticketEventRepository = ticketEventRepository;
        this.stateMachine = stateMachine;
        this.askRecordRepository = askRecordRepository;
        this.nominateProducer = nominateProducer;
        this.metricsService = metricsService;
    }

    /**
     * 坐席认领工单：OPEN → ASSIGNED。
     */
    @Transactional
    public Ticket claim(Long ticketId, Long agentId) {
        Ticket ticket = findTicketOrThrow(ticketId);

        // 防止重复认领
        if (!TicketStatus.OPEN.name().equals(ticket.getStatus())) {
            throw new BusinessException(ErrorCode.TICKET_ALREADY_ASSIGNED);
        }

        ticket.setAssigneeId(agentId);
        stateMachine.transit(ticket, TicketStatus.ASSIGNED, agentId,
                "{\"agentId\":" + agentId + "}");

        ticketRepository.save(ticket);
        log.info("Ticket claimed: ticketId={}, agentId={}", ticketId, agentId);
        return ticket;
    }

    /**
     * 坐席开始处理：ASSIGNED → IN_PROGRESS。
     */
    @Transactional
    public Ticket startProgress(Long ticketId, Long agentId) {
        Ticket ticket = findTicketOrThrow(ticketId);

        stateMachine.transit(ticket, TicketStatus.IN_PROGRESS, agentId,
                "{\"agentId\":" + agentId + "}");

        ticketRepository.save(ticket);
        log.info("Ticket in progress: ticketId={}, agentId={}", ticketId, agentId);
        return ticket;
    }

    /**
     * 坐席提交答复：IN_PROGRESS → RESOLVED。
     * 同时将答复回写到关联的 ask_record。
     */
    @Transactional
    public Ticket resolve(Long ticketId, Long agentId, ResolveRequest request) {
        Ticket ticket = findTicketOrThrow(ticketId);

        if (request.resolution() == null || request.resolution().isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "答复内容不能为空");
        }

        ticket.setResolution(request.resolution());
        stateMachine.transit(ticket, TicketStatus.RESOLVED, agentId,
                "{\"resolution\":\"" + request.resolution().substring(0, Math.min(200, request.resolution().length())) + "\"}");

        ticketRepository.save(ticket);

        // 回写 ask_record
        writeBackToAskRecord(ticket, request.resolution());

        // 埋点：工单解决
        metricsService.incrementTicketResolved();

        log.info("Ticket resolved: ticketId={}, agentId={}", ticketId, agentId);
        return ticket;
    }

    /**
     * 关闭工单（坐席选择不沉淀 / 管理员直接关闭）。
     * RESOLVED → CLOSED（不沉淀知识）
     */
    @Transactional
    public Ticket close(Long ticketId, Long operatorId) {
        Ticket ticket = findTicketOrThrow(ticketId);

        stateMachine.transit(ticket, TicketStatus.CLOSED, operatorId,
                "{\"reason\":\"closed_without_nomination\"}");

        ticketRepository.save(ticket);

        // 埋点：工单关闭
        metricsService.incrementTicketClosed();

        log.info("Ticket closed: ticketId={}, operatorId={}", ticketId, operatorId);
        return ticket;
    }

    /**
     * 工单解决后标记知识候选：RESOLVED → KNOWLEDGE_NOMINATED。
     * 通过 MQ 异步生成知识候选记录（由 NominateConsumer 消费处理）。
     */
    @Transactional
    public Ticket nominateKnowledge(Long ticketId, Long operatorId) {
        Ticket ticket = findTicketOrThrow(ticketId);

        stateMachine.transit(ticket, TicketStatus.KNOWLEDGE_NOMINATED, operatorId,
                "{\"reason\":\"knowledge_nomination\"}");

        ticketRepository.save(ticket);

        // 获取关联 ask_record 信息用于 MQ 消息
        AskRecord askRecord = askRecordRepository.findById(ticket.getAskRecordId()).orElse(null);
        String question = askRecord != null ? askRecord.getQuestion() : "";
        String resolution = ticket.getResolution() != null ? ticket.getResolution() : "";

        // 通过 MQ 异步生成知识候选
        if (nominateAsync) {
            nominateProducer.send(new NominateMessage(
                    ticketId,
                    ticket.getAskRecordId(),
                    question,
                    resolution
            ));
            log.info("Nominate message sent to MQ: ticketId={}, operatorId={}", ticketId, operatorId);
        }

        return ticket;
    }

    /**
     * 关闭已沉淀的工单：KNOWLEDGE_NOMINATED → CLOSED。
     */
    @Transactional
    public Ticket closeAfterNomination(Long ticketId, Long operatorId) {
        Ticket ticket = findTicketOrThrow(ticketId);

        stateMachine.transit(ticket, TicketStatus.CLOSED, operatorId,
                "{\"reason\":\"closed_after_nomination\"}");

        ticketRepository.save(ticket);

        // 埋点：工单关闭
        metricsService.incrementTicketClosed();

        log.info("Ticket closed after nomination: ticketId={}, operatorId={}", ticketId, operatorId);
        return ticket;
    }

    // ========== 查询接口 ==========

    /**
     * 按状态查询工单列表。
     */
    public List<TicketListItem> listByStatus(String status) {
        return ticketRepository.findByStatusOrderByCreatedAtDesc(status)
                .stream()
                .map(this::toListItem)
                .collect(Collectors.toList());
    }

    /**
     * 查询坐席的工单列表。
     */
    public List<TicketListItem> listByAssignee(Long assigneeId) {
        return ticketRepository.findByAssigneeIdOrderByCreatedAtDesc(assigneeId)
                .stream()
                .map(this::toListItem)
                .collect(Collectors.toList());
    }

    /**
     * 查询工单详情。
     */
    public TicketDetail getDetail(Long ticketId) {
        Ticket ticket = findTicketOrThrow(ticketId);
        AskRecord askRecord = askRecordRepository.findById(ticket.getAskRecordId())
                .orElse(null);

        return new TicketDetail(
                ticket.getId(),
                ticket.getAskRecordId(),
                askRecord != null ? askRecord.getQuestion() : null,
                askRecord != null ? askRecord.getCategory() : null,
                askRecord != null ? askRecord.getAnswer() : null,
                ticket.getAssigneeId(),
                ticket.getStatus(),
                ticket.getPriority(),
                ticket.getResolution(),
                ticket.getCreatedAt(),
                ticket.getUpdatedAt(),
                ticket.getResolvedAt(),
                ticket.getClosedAt()
        );
    }

    /**
     * 查询工单事件流水。
     */
    public List<TicketEvent> getEvents(Long ticketId) {
        return ticketEventRepository.findByTicketIdOrderByCreatedAtAsc(ticketId);
    }

    // ========== 内部方法 ==========

    private Ticket findTicketOrThrow(Long ticketId) {
        return ticketRepository.findById(ticketId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TICKET_NOT_FOUND));
    }

    /**
     * 将人工答复回写到关联的 ask_record。
     */
    private void writeBackToAskRecord(Ticket ticket, String resolution) {
        askRecordRepository.findById(ticket.getAskRecordId()).ifPresent(askRecord -> {
            askRecord.setAnswer(resolution);
            askRecord.setStatus("HUMAN_RESOLVED");
            askRecordRepository.save(askRecord);
            log.info("Ask record updated: recordId={}, status=HUMAN_RESOLVED", askRecord.getId());
        });
    }

    private TicketListItem toListItem(Ticket ticket) {
        AskRecord askRecord = askRecordRepository.findById(ticket.getAskRecordId()).orElse(null);
        return new TicketListItem(
                ticket.getId(),
                ticket.getAskRecordId(),
                askRecord != null ? askRecord.getQuestion() : null,
                askRecord != null ? askRecord.getCategory() : null,
                ticket.getAssigneeId(),
                ticket.getStatus(),
                ticket.getPriority(),
                ticket.getResolution(),
                ticket.getCreatedAt(),
                ticket.getUpdatedAt(),
                ticket.getResolvedAt()
        );
    }
}
