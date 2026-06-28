package com.ticketagent.mq.producer;

import com.ticketagent.mq.config.RabbitMqConfig;
import com.ticketagent.mq.message.HandoffMessage;
import com.ticketagent.mq.message.IngestMessage;
import com.ticketagent.mq.message.NominateMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MqProducerTest {

    @Mock private RabbitTemplate rabbitTemplate;
    @Captor private ArgumentCaptor<Object> messageCaptor;

    @Test
    void handoffProducer_sendsCorrectMessage() {
        HandoffProducer producer = new HandoffProducer(rabbitTemplate);
        HandoffMessage msg = new HandoffMessage(1L, 100L, "退款问题", "退款", "MEDIUM");

        producer.send(msg);

        verify(rabbitTemplate).convertAndSend(
                eq(RabbitMqConfig.TICKETAGENT_EXCHANGE),
                eq(RabbitMqConfig.HANDOFF_ROUTING_KEY),
                messageCaptor.capture()
        );
        assertThat(messageCaptor.getValue()).isInstanceOf(HandoffMessage.class);
        HandoffMessage sent = (HandoffMessage) messageCaptor.getValue();
        assertThat(sent.askRecordId()).isEqualTo(1L);
        assertThat(sent.question()).isEqualTo("退款问题");
    }

    @Test
    void nominateProducer_sendsCorrectMessage() {
        NominateProducer producer = new NominateProducer(rabbitTemplate);
        NominateMessage msg = new NominateMessage(1L, 50L, "退款多久", "3天到账");

        producer.send(msg);

        verify(rabbitTemplate).convertAndSend(
                eq(RabbitMqConfig.TICKETAGENT_EXCHANGE),
                eq(RabbitMqConfig.NOMINATE_ROUTING_KEY),
                messageCaptor.capture()
        );
        NominateMessage sent = (NominateMessage) messageCaptor.getValue();
        assertThat(sent.ticketId()).isEqualTo(1L);
        assertThat(sent.resolution()).isEqualTo("3天到账");
    }

    @Test
    void ingestProducer_sendsCorrectMessage() {
        IngestProducer producer = new IngestProducer(rabbitTemplate);
        IngestMessage msg = new IngestMessage(10L);

        producer.send(msg);

        verify(rabbitTemplate).convertAndSend(
                eq(RabbitMqConfig.TICKETAGENT_EXCHANGE),
                eq(RabbitMqConfig.INGEST_ROUTING_KEY),
                messageCaptor.capture()
        );
        IngestMessage sent = (IngestMessage) messageCaptor.getValue();
        assertThat(sent.candidateId()).isEqualTo(10L);
    }
}
