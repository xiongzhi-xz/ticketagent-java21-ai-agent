package com.ticketagent.ticket.service;

import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.ticket.TicketEventType;
import com.ticketagent.ticket.TicketStatus;
import com.ticketagent.ticket.entity.Ticket;
import com.ticketagent.ticket.entity.TicketEvent;
import com.ticketagent.ticket.repository.TicketEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TicketStateMachineTest {

    @Mock
    private TicketEventRepository eventRepository;

    private TicketStateMachine stateMachine;

    @BeforeEach
    void setUp() {
        stateMachine = new TicketStateMachine(eventRepository);
    }

    // ========== 合法迁移：主流程路径 ==========

    @Test
    void transit_openToAssigned_success() {
        Ticket ticket = createTicket(TicketStatus.OPEN);

        stateMachine.transit(ticket, TicketStatus.ASSIGNED, 100L, null);

        assertThat(ticket.getStatus()).isEqualTo("ASSIGNED");
        ArgumentCaptor<TicketEvent> captor = ArgumentCaptor.forClass(TicketEvent.class);
        verify(eventRepository).save(captor.capture());
        assertThat(captor.getValue().getEventType()).isEqualTo(TicketEventType.ASSIGNED.name());
        assertThat(captor.getValue().getOperatorId()).isEqualTo(100L);
        assertThat(captor.getValue().getTicketId()).isEqualTo(ticket.getId());
    }

    @Test
    void transit_assignedToInProgress_success() {
        Ticket ticket = createTicket(TicketStatus.ASSIGNED);

        stateMachine.transit(ticket, TicketStatus.IN_PROGRESS, 100L, null);

        assertThat(ticket.getStatus()).isEqualTo("IN_PROGRESS");
        ArgumentCaptor<TicketEvent> captor = ArgumentCaptor.forClass(TicketEvent.class);
        verify(eventRepository).save(captor.capture());
        assertThat(captor.getValue().getEventType()).isEqualTo(TicketEventType.IN_PROGRESS.name());
    }

    @Test
    void transit_inProgressToResolved_setsResolvedAt() {
        Ticket ticket = createTicket(TicketStatus.IN_PROGRESS);

        stateMachine.transit(ticket, TicketStatus.RESOLVED, 100L, "退款3天到账");

        assertThat(ticket.getStatus()).isEqualTo("RESOLVED");
        assertThat(ticket.getResolvedAt()).isNotNull();
        ArgumentCaptor<TicketEvent> captor = ArgumentCaptor.forClass(TicketEvent.class);
        verify(eventRepository).save(captor.capture());
        assertThat(captor.getValue().getEventType()).isEqualTo(TicketEventType.RESOLVED.name());
        assertThat(captor.getValue().getDetail()).isEqualTo("退款3天到账");
    }

    @Test
    void transit_resolvedToKnowledgeNominated_success() {
        Ticket ticket = createTicket(TicketStatus.RESOLVED);

        stateMachine.transit(ticket, TicketStatus.KNOWLEDGE_NOMINATED, 100L, null);

        assertThat(ticket.getStatus()).isEqualTo("KNOWLEDGE_NOMINATED");
        ArgumentCaptor<TicketEvent> captor = ArgumentCaptor.forClass(TicketEvent.class);
        verify(eventRepository).save(captor.capture());
        assertThat(captor.getValue().getEventType()).isEqualTo(TicketEventType.KNOWLEDGE_NOMINATED.name());
    }

    @Test
    void transit_knowledgeNominatedToClosed_setsClosedAt() {
        Ticket ticket = createTicket(TicketStatus.KNOWLEDGE_NOMINATED);

        stateMachine.transit(ticket, TicketStatus.CLOSED, 1L, null);

        assertThat(ticket.getStatus()).isEqualTo("CLOSED");
        assertThat(ticket.getClosedAt()).isNotNull();
        ArgumentCaptor<TicketEvent> captor = ArgumentCaptor.forClass(TicketEvent.class);
        verify(eventRepository).save(captor.capture());
        assertThat(captor.getValue().getEventType()).isEqualTo(TicketEventType.CLOSED.name());
    }

    // ========== 合法迁移：旁路路径 ==========

    @Test
    void transit_resolvedToClosed_skipNomination() {
        Ticket ticket = createTicket(TicketStatus.RESOLVED);

        stateMachine.transit(ticket, TicketStatus.CLOSED, 100L, "不沉淀知识");

        assertThat(ticket.getStatus()).isEqualTo("CLOSED");
        assertThat(ticket.getClosedAt()).isNotNull();
    }

    @Test
    void transit_openToClosed_adminDirectClose() {
        Ticket ticket = createTicket(TicketStatus.OPEN);

        stateMachine.transit(ticket, TicketStatus.CLOSED, 1L, "管理员直接关闭");

        assertThat(ticket.getStatus()).isEqualTo("CLOSED");
        assertThat(ticket.getClosedAt()).isNotNull();
    }

    // ========== 完整主流程串联 ==========

    @Test
    void transit_fullMainFlow_success() {
        Ticket ticket = createTicket(TicketStatus.OPEN);

        stateMachine.transit(ticket, TicketStatus.ASSIGNED, 100L, null);
        assertThat(ticket.getStatus()).isEqualTo("ASSIGNED");

        stateMachine.transit(ticket, TicketStatus.IN_PROGRESS, 100L, null);
        assertThat(ticket.getStatus()).isEqualTo("IN_PROGRESS");

        stateMachine.transit(ticket, TicketStatus.RESOLVED, 100L, "退款3天到账");
        assertThat(ticket.getStatus()).isEqualTo("RESOLVED");
        assertThat(ticket.getResolvedAt()).isNotNull();

        stateMachine.transit(ticket, TicketStatus.KNOWLEDGE_NOMINATED, 100L, null);
        assertThat(ticket.getStatus()).isEqualTo("KNOWLEDGE_NOMINATED");

        stateMachine.transit(ticket, TicketStatus.CLOSED, 1L, null);
        assertThat(ticket.getStatus()).isEqualTo("CLOSED");
        assertThat(ticket.getClosedAt()).isNotNull();

        // 5 次迁移产生 5 个事件
        verify(eventRepository, org.mockito.Mockito.times(5)).save(any(TicketEvent.class));
    }

    // ========== 非法迁移 ==========

    @Test
    void transit_openToInProgress_throws() {
        Ticket ticket = createTicket(TicketStatus.OPEN);

        assertThatThrownBy(() -> stateMachine.transit(ticket, TicketStatus.IN_PROGRESS, 100L, null))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.TICKET_STATE_INVALID);
    }

    @Test
    void transit_openToResolved_throws() {
        Ticket ticket = createTicket(TicketStatus.OPEN);

        assertThatThrownBy(() -> stateMachine.transit(ticket, TicketStatus.RESOLVED, 100L, null))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void transit_assignedToResolved_throws() {
        Ticket ticket = createTicket(TicketStatus.ASSIGNED);

        assertThatThrownBy(() -> stateMachine.transit(ticket, TicketStatus.RESOLVED, 100L, null))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void transit_inProgressToOpen_throws() {
        Ticket ticket = createTicket(TicketStatus.IN_PROGRESS);

        assertThatThrownBy(() -> stateMachine.transit(ticket, TicketStatus.OPEN, 100L, null))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void transit_closedToAny_throws() {
        Ticket ticket = createTicket(TicketStatus.CLOSED);

        for (TicketStatus target : TicketStatus.values()) {
            if (target == TicketStatus.CLOSED) continue;
            assertThatThrownBy(() -> stateMachine.transit(ticket, target, 100L, null))
                    .isInstanceOf(BusinessException.class);
        }
    }

    // ========== canTransit ==========

    @Test
    void canTransit_legalTransitions_returnTrue() {
        assertThat(stateMachine.canTransit(TicketStatus.OPEN, TicketStatus.ASSIGNED)).isTrue();
        assertThat(stateMachine.canTransit(TicketStatus.OPEN, TicketStatus.CLOSED)).isTrue();
        assertThat(stateMachine.canTransit(TicketStatus.ASSIGNED, TicketStatus.IN_PROGRESS)).isTrue();
        assertThat(stateMachine.canTransit(TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED)).isTrue();
        assertThat(stateMachine.canTransit(TicketStatus.RESOLVED, TicketStatus.KNOWLEDGE_NOMINATED)).isTrue();
        assertThat(stateMachine.canTransit(TicketStatus.RESOLVED, TicketStatus.CLOSED)).isTrue();
        assertThat(stateMachine.canTransit(TicketStatus.KNOWLEDGE_NOMINATED, TicketStatus.CLOSED)).isTrue();
    }

    @Test
    void canTransit_illegalTransitions_returnFalse() {
        assertThat(stateMachine.canTransit(TicketStatus.OPEN, TicketStatus.IN_PROGRESS)).isFalse();
        assertThat(stateMachine.canTransit(TicketStatus.OPEN, TicketStatus.RESOLVED)).isFalse();
        assertThat(stateMachine.canTransit(TicketStatus.ASSIGNED, TicketStatus.RESOLVED)).isFalse();
        assertThat(stateMachine.canTransit(TicketStatus.CLOSED, TicketStatus.OPEN)).isFalse();
        assertThat(stateMachine.canTransit(TicketStatus.CLOSED, TicketStatus.ASSIGNED)).isFalse();
        assertThat(stateMachine.canTransit(TicketStatus.IN_PROGRESS, TicketStatus.OPEN)).isFalse();
    }

    @Test
    void canTransit_sameState_returnsFalse() {
        for (TicketStatus status : TicketStatus.values()) {
            assertThat(stateMachine.canTransit(status, status)).isFalse();
        }
    }

    // ========== 事件详情 ==========

    @Test
    void transit_eventDetailPreserved() {
        Ticket ticket = createTicket(TicketStatus.OPEN);
        String detail = "{\"reason\":\"客户要求退款\"}";

        stateMachine.transit(ticket, TicketStatus.ASSIGNED, 100L, detail);

        ArgumentCaptor<TicketEvent> captor = ArgumentCaptor.forClass(TicketEvent.class);
        verify(eventRepository).save(captor.capture());
        assertThat(captor.getValue().getDetail()).isEqualTo(detail);
    }

    @Test
    void transit_nullDetail_noException() {
        Ticket ticket = createTicket(TicketStatus.OPEN);

        stateMachine.transit(ticket, TicketStatus.ASSIGNED, 100L, null);

        ArgumentCaptor<TicketEvent> captor = ArgumentCaptor.forClass(TicketEvent.class);
        verify(eventRepository).save(captor.capture());
        assertThat(captor.getValue().getDetail()).isNull();
    }

    // ========== 辅助方法 ==========

    private Ticket createTicket(TicketStatus status) {
        Ticket ticket = new Ticket(999L, "MEDIUM");
        ticket.setId(1L);
        ticket.setStatus(status.name());
        return ticket;
    }
}
