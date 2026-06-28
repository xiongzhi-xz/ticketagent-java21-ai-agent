package com.ticketagent.handoff.service;

import com.ticketagent.ask.entity.AskRecord;
import com.ticketagent.ask.repository.AskRecordRepository;
import com.ticketagent.ticket.TicketEventType;
import com.ticketagent.ticket.entity.Ticket;
import com.ticketagent.ticket.entity.TicketEvent;
import com.ticketagent.ticket.repository.TicketEventRepository;
import com.ticketagent.ticket.repository.TicketRepository;
import com.ticketagent.ticket.service.TicketStateMachine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HandoffServiceTest {

    @Mock private TicketRepository ticketRepository;
    @Mock private TicketEventRepository ticketEventRepository;
    @Mock private TicketStateMachine stateMachine;
    @Mock private AskRecordRepository askRecordRepository;

    private HandoffService handoffService;

    @BeforeEach
    void setUp() {
        handoffService = new HandoffService(
                ticketRepository, ticketEventRepository, stateMachine, askRecordRepository
        );
    }

    @Test
    void createTicketForLowConfidence_defaultPriority() {
        AskRecord record = new AskRecord(1L, "订单异常");
        record.setId(10L);
        record.setStatus("HANDOFF_REQUESTED");

        Ticket savedTicket = new Ticket(10L, "MEDIUM");
        savedTicket.setId(100L);
        when(ticketRepository.save(any(Ticket.class))).thenReturn(savedTicket);

        Ticket result = handoffService.createTicketForLowConfidence(record);

        // 验证工单创建
        assertThat(result.getId()).isEqualTo(100L);
        assertThat(result.getAskRecordId()).isEqualTo(10L);
        assertThat(result.getPriority()).isEqualTo("MEDIUM");
        assertThat(result.getStatus()).isEqualTo("OPEN");

        // 验证事件记录
        ArgumentCaptor<TicketEvent> eventCaptor = ArgumentCaptor.forClass(TicketEvent.class);
        verify(ticketEventRepository).save(eventCaptor.capture());
        TicketEvent event = eventCaptor.getValue();
        assertThat(event.getEventType()).isEqualTo(TicketEventType.CREATED.name());
        assertThat(event.getTicketId()).isEqualTo(100L);
        assertThat(event.getDetail()).contains("LOW_CONFIDENCE");
    }

    @Test
    void createTicketForLowConfidence_customPriority() {
        AskRecord record = new AskRecord(1L, "紧急问题");
        record.setId(20L);
        record.setStatus("HANDOFF_REQUESTED");

        Ticket savedTicket = new Ticket(20L, "HIGH");
        savedTicket.setId(200L);
        when(ticketRepository.save(any(Ticket.class))).thenReturn(savedTicket);

        Ticket result = handoffService.createTicketForLowConfidence(record, "HIGH");

        assertThat(result.getPriority()).isEqualTo("HIGH");

        ArgumentCaptor<Ticket> ticketCaptor = ArgumentCaptor.forClass(Ticket.class);
        verify(ticketRepository).save(ticketCaptor.capture());
        assertThat(ticketCaptor.getValue().getPriority()).isEqualTo("HIGH");
    }

    @Test
    void createTicketForLowConfidence_askRecordAlreadyHandoff() {
        AskRecord record = new AskRecord(1L, "订单异常");
        record.setId(10L);
        record.setStatus("HANDOFF_REQUESTED");

        Ticket savedTicket = new Ticket(10L, "MEDIUM");
        savedTicket.setId(100L);
        when(ticketRepository.save(any(Ticket.class))).thenReturn(savedTicket);

        handoffService.createTicketForLowConfidence(record);

        // 已是 HANDOFF_REQUESTED，不再 save
        verify(askRecordRepository, org.mockito.Mockito.never()).save(any(AskRecord.class));
    }

    @Test
    void createTicketForLowConfidence_askRecordNotYetHandoff_updatesStatus() {
        AskRecord record = new AskRecord(1L, "订单异常");
        record.setId(10L);
        record.setStatus("PENDING"); // 还没设置 HANDOFF_REQUESTED

        Ticket savedTicket = new Ticket(10L, "MEDIUM");
        savedTicket.setId(100L);
        when(ticketRepository.save(any(Ticket.class))).thenReturn(savedTicket);

        handoffService.createTicketForLowConfidence(record);

        // 应该更新 askRecord 状态
        verify(askRecordRepository).save(record);
        assertThat(record.getStatus()).isEqualTo("HANDOFF_REQUESTED");
    }

    @Test
    void createTicketForLowConfidence_nullPriority_defaultsToMedium() {
        AskRecord record = new AskRecord(1L, "问题");
        record.setId(10L);
        record.setStatus("HANDOFF_REQUESTED");

        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> {
            Ticket t = invocation.getArgument(0);
            t.setId(100L);
            return t;
        });

        Ticket result = handoffService.createTicketForLowConfidence(record, null);

        assertThat(result.getPriority()).isEqualTo("MEDIUM");
    }
}
