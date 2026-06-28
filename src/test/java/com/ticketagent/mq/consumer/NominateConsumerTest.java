package com.ticketagent.mq.consumer;

import com.ticketagent.ask.repository.AskRecordRepository;
import com.ticketagent.mq.message.NominateMessage;
import com.ticketagent.nominate.entity.KnowledgeCandidate;
import com.ticketagent.nominate.repository.KnowledgeCandidateRepository;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NominateConsumerTest {

    @Mock private KnowledgeCandidateRepository candidateRepository;
    @Mock private AskRecordRepository askRecordRepository;
    @Mock private Channel channel;

    private NominateConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new NominateConsumer(candidateRepository, askRecordRepository);
    }

    // ========== 正常创建候选 ==========

    @Test
    void onNominate_newTicket_createsCandidate() throws Exception {
        NominateMessage msg = new NominateMessage(1L, 10L, "退款多久", "3天到账");

        when(candidateRepository.findByTicketId(1L)).thenReturn(Collections.emptyList());
        when(candidateRepository.save(any(KnowledgeCandidate.class))).thenAnswer(inv -> {
            KnowledgeCandidate c = inv.getArgument(0);
            c.setId(100L);
            return c;
        });

        consumer.onNominate(msg, channel, 1L);

        ArgumentCaptor<KnowledgeCandidate> captor = ArgumentCaptor.forClass(KnowledgeCandidate.class);
        verify(candidateRepository).save(captor.capture());
        assertThat(captor.getValue().getTicketId()).isEqualTo(1L);
        assertThat(captor.getValue().getQuestion()).isEqualTo("退款多久");
        assertThat(captor.getValue().getAnswer()).isEqualTo("3天到账");
        assertThat(captor.getValue().getStatus()).isEqualTo("PENDING");

        verify(channel).basicAck(1L, false);
    }

    // ========== 幂等：已有候选 ==========

    @Test
    void onNominate_existingCandidate_skipsAndAcks() throws Exception {
        NominateMessage msg = new NominateMessage(1L, 10L, "退款多久", "3天到账");

        KnowledgeCandidate existing = new KnowledgeCandidate(1L, "退款多久", "3天到账");
        when(candidateRepository.findByTicketId(1L)).thenReturn(List.of(existing));

        consumer.onNominate(msg, channel, 1L);

        verify(candidateRepository, never()).save(any());
        verify(channel).basicAck(1L, false);
    }

    // ========== 异常时 nack + requeue ==========

    @Test
    void onNominate_exception_nacksAndRequeues() throws Exception {
        NominateMessage msg = new NominateMessage(1L, 10L, "退款多久", "3天到账");

        when(candidateRepository.findByTicketId(1L)).thenThrow(new RuntimeException("DB down"));

        consumer.onNominate(msg, channel, 1L);

        verify(channel).basicNack(1L, false, true);
    }
}
