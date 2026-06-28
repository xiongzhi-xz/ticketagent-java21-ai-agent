package com.ticketagent.mq.consumer;

import com.ticketagent.ask.entity.AskRecord;
import com.ticketagent.ask.repository.AskRecordRepository;
import com.ticketagent.mq.config.RabbitMqConfig;
import com.ticketagent.mq.message.NominateMessage;
import com.ticketagent.nominate.entity.KnowledgeCandidate;
import com.ticketagent.nominate.repository.KnowledgeCandidateRepository;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 知识提名消息消费者 — 接收 NominateMessage，异步生成知识候选。
 *
 * 幂等逻辑：同 ticketId 不重复生成候选。
 */
@Component
public class NominateConsumer {

    private static final Logger log = LoggerFactory.getLogger(NominateConsumer.class);

    private final KnowledgeCandidateRepository candidateRepository;
    private final AskRecordRepository askRecordRepository;

    public NominateConsumer(KnowledgeCandidateRepository candidateRepository,
                            AskRecordRepository askRecordRepository) {
        this.candidateRepository = candidateRepository;
        this.askRecordRepository = askRecordRepository;
    }

    @RabbitListener(queues = RabbitMqConfig.NOMINATE_QUEUE)
    @Transactional
    public void onNominate(NominateMessage message, Channel channel,
                           @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws Exception {
        try {
            log.info("Nominate message received: ticketId={}", message.ticketId());

            // 幂等检查：同 ticketId 是否已有候选
            List<KnowledgeCandidate> existing = candidateRepository.findByTicketId(message.ticketId());
            if (!existing.isEmpty()) {
                log.warn("Knowledge candidate already exists for ticketId={}, skipping", message.ticketId());
                channel.basicAck(deliveryTag, false);
                return;
            }

            // 创建知识候选
            KnowledgeCandidate candidate = new KnowledgeCandidate(
                    message.ticketId(),
                    message.question(),
                    message.resolution()
            );
            candidateRepository.save(candidate);

            log.info("Knowledge candidate created via MQ: ticketId={}", message.ticketId());
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            log.error("Nominate message processing failed: ticketId={}", message.ticketId(), e);
            channel.basicNack(deliveryTag, false, true);
        }
    }
}
