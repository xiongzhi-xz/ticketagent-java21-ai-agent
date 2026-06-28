package com.ticketagent.mq.consumer;

import com.ticketagent.mq.config.RabbitMqConfig;
import com.ticketagent.mq.message.IngestMessage;
import com.ticketagent.review.service.IngestService;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

/**
 * 知识入库消息消费者 — 接收 IngestMessage，异步执行 Embedding 入库。
 *
 * 幂等逻辑：IngestService 内部校验 INGESTED 状态跳过。
 */
@Component
public class IngestConsumer {

    private static final Logger log = LoggerFactory.getLogger(IngestConsumer.class);

    private final IngestService ingestService;

    public IngestConsumer(IngestService ingestService) {
        this.ingestService = ingestService;
    }

    @RabbitListener(queues = RabbitMqConfig.INGEST_QUEUE)
    public void onIngest(IngestMessage message, Channel channel,
                         @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws Exception {
        try {
            log.info("Ingest message received: candidateId={}", message.candidateId());

            ingestService.ingestCandidate(message.candidateId());

            log.info("Knowledge ingested via MQ: candidateId={}", message.candidateId());
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            log.error("Ingest message processing failed: candidateId={}", message.candidateId(), e);
            // Embedding 失败不重试（可能 LLM 不可用），ACK 后通过手动 /ingest 重试
            channel.basicAck(deliveryTag, false);
        }
    }
}
