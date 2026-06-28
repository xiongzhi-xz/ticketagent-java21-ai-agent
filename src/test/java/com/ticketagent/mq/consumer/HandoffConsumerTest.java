package com.ticketagent.mq.consumer;

import com.ticketagent.ask.entity.AskRecord;
import com.ticketagent.ask.repository.AskRecordRepository;
import com.ticketagent.metrics.MetricsService;
import com.ticketagent.mq.message.HandoffMessage;
import com.ticketagent.ticket.TicketEventType;
import com.ticketagent.ticket.entity.Ticket;
import com.ticketagent.ticket.entity.TicketEvent;
import com.ticketagent.ticket.repository.TicketEventRepository;
import com.ticketagent.ticket.repository.TicketRepository;
import com.ticketagent.ticket.service.TicketStateMachine;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HandoffConsumerTest {

    @Mock private TicketRepository ticketRepository;
    @Mock private TicketEventRepository ticketEventRepository;
    @Mock private TicketStateMachine stateMachine;
    @Mock private AskRecordRepository askRecordRepository;
    @Mock private MetricsService metricsService;
    @Mock private Channel channel;

    private HandoffConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new HandoffConsumer(
                ticketRepository, ticketEventRepository, stateMachine, askRecordRepository, metricsService
        );
    }

    // ========== 正常创建工单 ==========

    @Test
    void onHandoff_newRecord_createsTicketAndEvent() throws Exception {
        HandoffMessage msg = new HandoffMessage(10L, 1L, "物流卡了", "物流", "MEDIUM");

        when(ticketRepository.findByAskRecordId(10L)).thenReturn(Collections.emptyList());
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(inv -> {
            Ticket t = inv.getArgument(0);
            t.setId(100L);
            return t;
        });
        when(askRecordRepository.findById(10L)).thenReturn(Optional.of(
                createAskRecord(10L, "PENDING")
        ));

        consumer.onHandoff(msg, channel, 1L);

        // 验证工单保存
        ArgumentCaptor<Ticket> ticketCaptor = ArgumentCaptor.forClass(Ticket.class);
        verify(ticketRepository).save(ticketCaptor.capture());
        assertThat(ticketCaptor.getValue().getAskRecordId()).isEqualTo(10L);
        assertThat(ticketCaptor.getValue().getPriority()).isEqualTo("MEDIUM");

        // 验证事件保存
        ArgumentCaptor<TicketEvent> eventCaptor = ArgumentCaptor.forClass(TicketEvent.class);
        verify(ticketEventRepository).save(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getTicketId()).isEqualTo(100L);
        assertThat(eventCaptor.getValue().getEventType()).isEqualTo(TicketEventType.CREATED.name());

        // 验证 askRecord 状态更新
        verify(askRecordRepository).save(any(AskRecord.class));

        // 验证 ack
        verify(channel).basicAck(1L, false);
        verify(metricsService).incrementTicketOpen();
    }

    // ========== 幂等：已有工单 ==========

    @Test
    void onHandoff_existingTicket_skipsAndAcks() throws Exception {
        HandoffMessage msg = new HandoffMessage(10L, 1L, "物流卡了", "物流", "MEDIUM");

        when(ticketRepository.findByAskRecordId(10L)).thenReturn(List.of(new Ticket(10L, "MEDIUM")));

        consumer.onHandoff(msg, channel, 1L);

        verify(ticketRepository, never()).save(any());
        verify(ticketEventRepository, never()).save(any());
        verify(channel).basicAck(1L, false);
    }

    // ========== 优先级为空时默认 MEDIUM ==========

    @Test
    void onHandoff_nullPriority_defaultsToMedium() throws Exception {
        HandoffMessage msg = new HandoffMessage(10L, 1L, "问题", "退款", null);

        when(ticketRepository.findByAskRecordId(10L)).thenReturn(Collections.emptyList());
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(inv -> {
            Ticket t = inv.getArgument(0);
            t.setId(100L);
            return t;
        });
        when(askRecordRepository.findById(10L)).thenReturn(Optional.of(
                createAskRecord(10L, "HANDOFF_REQUESTED")
        ));

        consumer.onHandoff(msg, channel, 1L);

        ArgumentCaptor<Ticket> ticketCaptor = ArgumentCaptor.forClass(Ticket.class);
        verify(ticketRepository).save(ticketCaptor.capture());
        assertThat(ticketCaptor.getValue().getPriority()).isEqualTo("MEDIUM");
    }

    // ========== askRecord 已是 HANDOFF_REQUESTED 不重新保存 ==========

    @Test
    void onHandoff_askRecordAlreadyHandoff_doesNotSaveAgain() throws Exception {
        HandoffMessage msg = new HandoffMessage(10L, 1L, "问题", "退款", "MEDIUM");

        when(ticketRepository.findByAskRecordId(10L)).thenReturn(Collections.emptyList());
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(inv -> {
            Ticket t = inv.getArgument(0);
            t.setId(100L);
            return t;
        });
        when(askRecordRepository.findById(10L)).thenReturn(Optional.of(
                createAskRecord(10L, "HANDOFF_REQUESTED")
        ));

        consumer.onHandoff(msg, channel, 1L);

        verify(askRecordRepository, never()).save(any(AskRecord.class));
    }

    // ========== askRecord 不存在时不报错 ==========

    @Test
    void onHandoff_askRecordNotFound_stillCreatesTicket() throws Exception {
        HandoffMessage msg = new HandoffMessage(999L, 1L, "问题", "退款", "MEDIUM");

        when(ticketRepository.findByAskRecordId(999L)).thenReturn(Collections.emptyList());
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(inv -> {
            Ticket t = inv.getArgument(0);
            t.setId(100L);
            return t;
        });
        when(askRecordRepository.findById(999L)).thenReturn(Optional.empty());

        consumer.onHandoff(msg, channel, 1L);

        verify(channel).basicAck(1L, false);
    }

    // ========== 异常时 nack + requeue ==========

    @Test
    void onHandoff_exception_nacksAndRequeues() throws Exception {
        HandoffMessage msg = new HandoffMessage(10L, 1L, "问题", "退款", "MEDIUM");

        when(ticketRepository.findByAskRecordId(10L)).thenThrow(new RuntimeException("DB down"));

        consumer.onHandoff(msg, channel, 1L);

        verify(channel).basicNack(1L, false, true);
    }

    private AskRecord createAskRecord(Long id, String status) {
        AskRecord record = new AskRecord(1L, "问题内容");
        record.setId(id);
        record.setStatus(status);
        return record;
    }
}
