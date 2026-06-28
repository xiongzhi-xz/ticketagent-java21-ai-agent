package com.ticketagent.ticket.service;

import com.ticketagent.ask.entity.AskRecord;
import com.ticketagent.ask.repository.AskRecordRepository;
import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.mq.message.NominateMessage;
import com.ticketagent.mq.producer.NominateProducer;
import com.ticketagent.metrics.MetricsService;
import com.ticketagent.ticket.TicketEventType;
import com.ticketagent.ticket.TicketStatus;
import com.ticketagent.ticket.dto.ResolveRequest;
import com.ticketagent.ticket.dto.TicketDetail;
import com.ticketagent.ticket.dto.TicketListItem;
import com.ticketagent.ticket.entity.Ticket;
import com.ticketagent.ticket.entity.TicketEvent;
import com.ticketagent.ticket.repository.TicketEventRepository;
import com.ticketagent.ticket.repository.TicketRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TicketServiceTest {

    @Mock private TicketRepository ticketRepository;
    @Mock private TicketEventRepository ticketEventRepository;
    @Mock private TicketStateMachine stateMachine;
    @Mock private AskRecordRepository askRecordRepository;
    @Mock private NominateProducer nominateProducer;
    @Mock private MetricsService metricsService;

    private TicketService ticketService;

    @BeforeEach
    void setUp() throws Exception {
        ticketService = new TicketService(
                ticketRepository, ticketEventRepository, stateMachine, askRecordRepository,
                nominateProducer, metricsService
        );
        // 设置 @Value 字段
        setField(ticketService, "nominateAsync", true);

        // 模拟 stateMachine.transit() 的副作用：更新 ticket 状态
        lenient().doAnswer(invocation -> {
            Ticket ticket = invocation.getArgument(0);
            TicketStatus target = invocation.getArgument(1);
            ticket.setStatus(target.name());
            if (target == TicketStatus.RESOLVED) {
                ticket.setResolvedAt(LocalDateTime.now());
            } else if (target == TicketStatus.CLOSED) {
                ticket.setClosedAt(LocalDateTime.now());
            }
            return new TicketEvent(ticket.getId(), TicketEventType.CREATED, null, null);
        }).when(stateMachine).transit(any(Ticket.class), any(TicketStatus.class), any(Long.class), any(String.class));
    }

    // ========== 认领 ==========

    @Test
    void claim_openTicket_assignsAgent() {
        Ticket ticket = createTicket(1L, TicketStatus.OPEN);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenReturn(ticket);

        ticketService.claim(1L, 100L);

        assertThat(ticket.getAssigneeId()).isEqualTo(100L);
        assertThat(ticket.getStatus()).isEqualTo("ASSIGNED");
        verify(stateMachine).transit(any(Ticket.class), eq(TicketStatus.ASSIGNED), eq(100L), any(String.class));
        verify(ticketRepository).save(ticket);
    }

    @Test
    void claim_alreadyAssigned_throws() {
        Ticket ticket = createTicket(1L, TicketStatus.ASSIGNED);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> ticketService.claim(1L, 100L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.TICKET_ALREADY_ASSIGNED);
    }

    // ========== 开始处理 ==========

    @Test
    void startProgress_assignedTicket_success() {
        Ticket ticket = createTicket(1L, TicketStatus.ASSIGNED);
        ticket.setAssigneeId(100L);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenReturn(ticket);

        ticketService.startProgress(1L, 100L);

        assertThat(ticket.getStatus()).isEqualTo("IN_PROGRESS");
        verify(stateMachine).transit(any(Ticket.class), eq(TicketStatus.IN_PROGRESS), eq(100L), any(String.class));
        verify(ticketRepository).save(ticket);
    }

    // ========== 提交答复 ==========

    @Test
    void resolve_inProgressTicket_writesBackToAskRecord() {
        Ticket ticket = createTicket(1L, TicketStatus.IN_PROGRESS);
        ticket.setAskRecordId(50L);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenReturn(ticket);

        AskRecord askRecord = new AskRecord(1L, "退款问题");
        askRecord.setId(50L);
        askRecord.setStatus("HANDOFF_REQUESTED");
        when(askRecordRepository.findById(50L)).thenReturn(Optional.of(askRecord));
        when(askRecordRepository.save(any(AskRecord.class))).thenReturn(askRecord);

        ticketService.resolve(1L, 100L, new ResolveRequest("退款3天到账"));

        assertThat(ticket.getResolution()).isEqualTo("退款3天到账");
        assertThat(ticket.getStatus()).isEqualTo("RESOLVED");
        // 回写 ask_record
        assertThat(askRecord.getStatus()).isEqualTo("HUMAN_RESOLVED");
        assertThat(askRecord.getAnswer()).isEqualTo("退款3天到账");
        verify(askRecordRepository).save(askRecord);
    }

    @Test
    void resolve_emptyResolution_throws() {
        Ticket ticket = createTicket(1L, TicketStatus.IN_PROGRESS);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> ticketService.resolve(1L, 100L, new ResolveRequest("")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.PARAM_INVALID);
    }

    @Test
    void resolve_nullResolution_throws() {
        Ticket ticket = createTicket(1L, TicketStatus.IN_PROGRESS);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> ticketService.resolve(1L, 100L, new ResolveRequest(null)))
                .isInstanceOf(BusinessException.class);
    }

    // ========== 关闭 ==========

    @Test
    void close_resolvedTicket_success() {
        Ticket ticket = createTicket(1L, TicketStatus.RESOLVED);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenReturn(ticket);

        ticketService.close(1L, 1L);

        assertThat(ticket.getStatus()).isEqualTo("CLOSED");
        assertThat(ticket.getClosedAt()).isNotNull();
        verify(ticketRepository).save(ticket);
    }

    // ========== 知识沉淀标记 ==========

    @Test
    void nominateKnowledge_resolvedTicket_sendsMqMessage() {
        Ticket ticket = createTicket(1L, TicketStatus.RESOLVED);
        ticket.setAskRecordId(50L);
        ticket.setResolution("退款3天到账");
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenReturn(ticket);

        AskRecord askRecord = new AskRecord(1L, "退款多久到账");
        askRecord.setId(50L);
        when(askRecordRepository.findById(50L)).thenReturn(Optional.of(askRecord));

        ticketService.nominateKnowledge(1L, 100L);

        assertThat(ticket.getStatus()).isEqualTo("KNOWLEDGE_NOMINATED");
        verify(nominateProducer).send(any(NominateMessage.class));
    }

    @Test
    void closeAfterNomination_nominatedTicket_success() {
        Ticket ticket = createTicket(1L, TicketStatus.KNOWLEDGE_NOMINATED);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenReturn(ticket);

        ticketService.closeAfterNomination(1L, 1L);

        assertThat(ticket.getStatus()).isEqualTo("CLOSED");
        assertThat(ticket.getClosedAt()).isNotNull();
    }

    // ========== 查询 ==========

    @Test
    void listByStatus_returnsMappedItems() {
        Ticket ticket = createTicket(1L, TicketStatus.OPEN);
        when(ticketRepository.findByStatusOrderByCreatedAtDesc("OPEN")).thenReturn(List.of(ticket));

        AskRecord askRecord = new AskRecord(1L, "退款问题");
        askRecord.setId(999L);
        askRecord.setCategory("退款");
        when(askRecordRepository.findById(999L)).thenReturn(Optional.of(askRecord));

        List<TicketListItem> items = ticketService.listByStatus("OPEN");

        assertThat(items).hasSize(1);
        assertThat(items.get(0).question()).isEqualTo("退款问题");
        assertThat(items.get(0).category()).isEqualTo("退款");
    }

    @Test
    void getDetail_withAskRecord_returnsFullDetail() {
        Ticket ticket = createTicket(1L, TicketStatus.ASSIGNED);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        AskRecord askRecord = new AskRecord(1L, "退款问题");
        askRecord.setId(999L);
        askRecord.setCategory("退款");
        askRecord.setAnswer("AI 答复内容");
        when(askRecordRepository.findById(999L)).thenReturn(Optional.of(askRecord));

        TicketDetail detail = ticketService.getDetail(1L);

        assertThat(detail.question()).isEqualTo("退款问题");
        assertThat(detail.category()).isEqualTo("退款");
        assertThat(detail.answer()).isEqualTo("AI 答复内容");
    }

    @Test
    void getEvents_returnsOrderedEvents() {
        TicketEvent event1 = new TicketEvent(1L, TicketEventType.CREATED, null, null);
        TicketEvent event2 = new TicketEvent(1L, TicketEventType.ASSIGNED, 100L, null);
        when(ticketEventRepository.findByTicketIdOrderByCreatedAtAsc(1L))
                .thenReturn(List.of(event1, event2));

        List<TicketEvent> events = ticketService.getEvents(1L);

        assertThat(events).hasSize(2);
        assertThat(events.get(0).getEventType()).isEqualTo("CREATED");
        assertThat(events.get(1).getEventType()).isEqualTo("ASSIGNED");
    }

    // ========== 工单不存在 ==========

    @Test
    void claim_ticketNotFound_throws() {
        when(ticketRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ticketService.claim(999L, 100L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.TICKET_NOT_FOUND);
    }

    @Test
    void resolve_ticketNotFound_throws() {
        when(ticketRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ticketService.resolve(999L, 100L, new ResolveRequest("答复")))
                .isInstanceOf(BusinessException.class);
    }

    // ========== 完整坐席操作流程 ==========

    @Test
    void fullAgentWorkflow_claimProgressResolve() {
        Ticket ticket = createTicket(1L, TicketStatus.OPEN);
        ticket.setAskRecordId(50L);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenReturn(ticket);

        AskRecord askRecord = new AskRecord(1L, "物流卡了");
        askRecord.setId(50L);
        when(askRecordRepository.findById(50L)).thenReturn(Optional.of(askRecord));
        when(askRecordRepository.save(any(AskRecord.class))).thenReturn(askRecord);

        // 1. 认领
        ticketService.claim(1L, 100L);
        assertThat(ticket.getStatus()).isEqualTo("ASSIGNED");

        // 2. 开始处理（ticket 已被 doAnswer 修改为 ASSIGNED）
        ticketService.startProgress(1L, 100L);
        assertThat(ticket.getStatus()).isEqualTo("IN_PROGRESS");

        // 3. 提交答复
        ticketService.resolve(1L, 100L, new ResolveRequest("已联系物流，3天内到"));
        assertThat(ticket.getStatus()).isEqualTo("RESOLVED");
        assertThat(askRecord.getStatus()).isEqualTo("HUMAN_RESOLVED");
    }

    // ========== listByAssignee ==========

    @Test
    void listByAssignee_returnsMappedItems() {
        Ticket ticket = createTicket(1L, TicketStatus.ASSIGNED);
        ticket.setAssigneeId(100L);
        when(ticketRepository.findByAssigneeIdOrderByCreatedAtDesc(100L)).thenReturn(List.of(ticket));

        AskRecord askRecord = new AskRecord(1L, "退款问题");
        askRecord.setId(999L);
        askRecord.setCategory("退款");
        when(askRecordRepository.findById(999L)).thenReturn(Optional.of(askRecord));

        List<TicketListItem> items = ticketService.listByAssignee(100L);

        assertThat(items).hasSize(1);
        assertThat(items.get(0).question()).isEqualTo("退款问题");
    }

    // ========== resolve 时 askRecord 不存在（不报错，静默跳过回写） ==========

    @Test
    void resolve_askRecordNotFound_noError() {
        Ticket ticket = createTicket(1L, TicketStatus.IN_PROGRESS);
        ticket.setAskRecordId(999L);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenReturn(ticket);
        when(askRecordRepository.findById(999L)).thenReturn(Optional.empty());

        // 不应抛异常
        ticketService.resolve(1L, 100L, new ResolveRequest("退款3天到账"));

        assertThat(ticket.getStatus()).isEqualTo("RESOLVED");
        verify(metricsService).incrementTicketResolved();
    }

    // ========== resolve 验证 MetricsService 调用 ==========

    @Test
    void resolve_incrementsMetricsResolved() {
        Ticket ticket = createTicket(1L, TicketStatus.IN_PROGRESS);
        ticket.setAskRecordId(50L);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenReturn(ticket);

        AskRecord askRecord = new AskRecord(1L, "问题");
        askRecord.setId(50L);
        when(askRecordRepository.findById(50L)).thenReturn(Optional.of(askRecord));

        ticketService.resolve(1L, 100L, new ResolveRequest("已解决"));

        verify(metricsService).incrementTicketResolved();
    }

    // ========== 辅助方法 ==========

    private Ticket createTicket(Long id, TicketStatus status) {
        Ticket ticket = new Ticket(999L, "MEDIUM");
        ticket.setId(id);
        ticket.setStatus(status.name());
        return ticket;
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
