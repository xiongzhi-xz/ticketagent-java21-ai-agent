package com.ticketagent.mq.producer;

import com.ticketagent.mq.config.RabbitMqConfig;
import com.ticketagent.mq.message.IngestMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * 知识入库消息生产者 — 审核通过后发送 IngestMessage 到 MQ。
 */
@Component
public class IngestProducer {

    private static final Logger log = LoggerFactory.getLogger(IngestProducer.class);

    private final RabbitTemplate rabbitTemplate;

    public IngestProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    /**
     * 发送知识入库消息。
     * 幂等 Key: candidateId
     */
    public void send(IngestMessage message) {
        rabbitTemplate.convertAndSend(
                RabbitMqConfig.TICKETAGENT_EXCHANGE,
                RabbitMqConfig.INGEST_ROUTING_KEY,
                message
        );
        log.info("Ingest message sent: candidateId={}", message.candidateId());
    }
}
