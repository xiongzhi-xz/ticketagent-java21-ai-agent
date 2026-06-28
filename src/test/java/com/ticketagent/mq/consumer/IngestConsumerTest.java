package com.ticketagent.mq.consumer;

import com.ticketagent.mq.message.IngestMessage;
import com.ticketagent.review.service.IngestService;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IngestConsumerTest {

    @Mock private IngestService ingestService;
    @Mock private Channel channel;

    private IngestConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new IngestConsumer(ingestService);
    }

    // ========== 正常入库 ==========

    @Test
    void onIngest_success_callsIngestAndAcks() throws Exception {
        IngestMessage msg = new IngestMessage(1L);

        consumer.onIngest(msg, channel, 1L);

        verify(ingestService).ingestCandidate(1L);
        verify(channel).basicAck(1L, false);
    }

    // ========== IngestService 异常时仍 ack（不重试） ==========

    @Test
    void onIngest_exception_stillAcks() throws Exception {
        IngestMessage msg = new IngestMessage(1L);

        doThrow(new RuntimeException("Embedding failed")).when(ingestService).ingestCandidate(1L);

        consumer.onIngest(msg, channel, 1L);

        // 关键：IngestConsumer 与 HandoffConsumer/NominateConsumer 不同，失败时仍 ack 而非 nack
        verify(channel).basicAck(1L, false);
        verify(channel, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
    }
}
