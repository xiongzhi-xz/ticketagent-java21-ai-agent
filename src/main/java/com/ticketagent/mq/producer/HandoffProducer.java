package com.ticketagent.mq.producer;

import com.ticketagent.mq.config.RabbitMqConfig;
import com.ticketagent.mq.message.HandoffMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * 转人工消息生产者 — 低置信度时发送 HandoffMessage 到 MQ。
 */
@Component
public class HandoffProducer {

    private static final Logger log = LoggerFactory.getLogger(HandoffProducer.class);

    private final RabbitTemplate rabbitTemplate;

    public HandoffProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    /**
     * 发送转人工消息。
     * 幂等 Key: askRecordId
     */
    public void send(HandoffMessage message) {
        rabbitTemplate.convertAndSend(
                RabbitMqConfig.TICKETAGENT_EXCHANGE,
                RabbitMqConfig.HANDOFF_ROUTING_KEY,
                message
        );
        log.info("Handoff message sent: askRecordId={}", message.askRecordId());
    }
}
