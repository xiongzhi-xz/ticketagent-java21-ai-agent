package com.ticketagent.mq.producer;

import com.ticketagent.mq.config.RabbitMqConfig;
import com.ticketagent.mq.message.NominateMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * 知识提名消息生产者 — 工单解决后发送 NominateMessage 到 MQ。
 */
@Component
public class NominateProducer {

    private static final Logger log = LoggerFactory.getLogger(NominateProducer.class);

    private final RabbitTemplate rabbitTemplate;

    public NominateProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    /**
     * 发送知识提名消息。
     * 幂等 Key: ticketId
     */
    public void send(NominateMessage message) {
        rabbitTemplate.convertAndSend(
                RabbitMqConfig.TICKETAGENT_EXCHANGE,
                RabbitMqConfig.NOMINATE_ROUTING_KEY,
                message
        );
        log.info("Nominate message sent: ticketId={}", message.ticketId());
    }
}
