package com.ticketagent.mq.consumer;

import com.ticketagent.ask.entity.AskRecord;
import com.ticketagent.ask.repository.AskRecordRepository;
import com.ticketagent.mq.config.RabbitMqConfig;
import com.ticketagent.mq.message.HandoffMessage;
import com.ticketagent.metrics.MetricsService;
import com.ticketagent.ticket.TicketEventType;
import com.ticketagent.ticket.entity.Ticket;
import com.ticketagent.ticket.entity.TicketEvent;
import com.ticketagent.ticket.repository.TicketEventRepository;
import com.ticketagent.ticket.repository.TicketRepository;
import com.ticketagent.ticket.service.TicketStateMachine;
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
 * 转人工消息消费者 — 接收 HandoffMessage，异步创建工单。
 *
 * 幂等逻辑：同 askRecordId 不重复创建工单。
 */
@Component
public class HandoffConsumer {

    private static final Logger log = LoggerFactory.getLogger(HandoffConsumer.class);

    private final TicketRepository ticketRepository;
    private final TicketEventRepository ticketEventRepository;
    private final TicketStateMachine stateMachine;
    private final AskRecordRepository askRecordRepository;
    private final MetricsService metricsService;

    public HandoffConsumer(TicketRepository ticketRepository,
                           TicketEventRepository ticketEventRepository,
                           TicketStateMachine stateMachine,
                           AskRecordRepository askRecordRepository,
                           MetricsService metricsService) {
        this.ticketRepository = ticketRepository;
        this.ticketEventRepository = ticketEventRepository;
        this.stateMachine = stateMachine;
        this.askRecordRepository = askRecordRepository;
        this.metricsService = metricsService;
    }

    @RabbitListener(queues = RabbitMqConfig.HANDOFF_QUEUE)
    @Transactional
    public void onHandoff(HandoffMessage message, Channel channel,
                          @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws Exception {
        try {
            log.info("Handoff message received: askRecordId={}", message.askRecordId());

            // 幂等检查：同一 ask_record 是否已有工单
            List<Ticket> existing = ticketRepository.findByAskRecordId(message.askRecordId());
            if (!existing.isEmpty()) {
                log.warn("Ticket already exists for askRecordId={}, skipping", message.askRecordId());
                channel.basicAck(deliveryTag, false);
                return;
            }

            // 创建工单
            Ticket ticket = new Ticket(message.askRecordId(),
                    message.priority() != null ? message.priority() : "MEDIUM");
            ticket = ticketRepository.save(ticket);

            // 产生 CREATED 事件
            TicketEvent createdEvent = new TicketEvent(
                    ticket.getId(),
                    TicketEventType.CREATED,
                    null,
                    "{\"reason\":\"LOW_CONFIDENCE\",\"askRecordId\":" + message.askRecordId() + "}"
            );
            ticketEventRepository.save(createdEvent);

            // 更新 ask_record 状态
            askRecordRepository.findById(message.askRecordId()).ifPresent(askRecord -> {
                if (!"HANDOFF_REQUESTED".equals(askRecord.getStatus())) {
                    askRecord.setStatus("HANDOFF_REQUESTED");
                    askRecordRepository.save(askRecord);
                }
            });

            log.info("Handoff ticket created via MQ: ticketId={}, askRecordId={}", ticket.getId(), message.askRecordId());
            // 埋点：新开工单
            metricsService.incrementTicketOpen();
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            log.error("Handoff message processing failed: askRecordId={}", message.askRecordId(), e);
            // 消息重新入队（最多重试 3 次后丢弃）
            channel.basicNack(deliveryTag, false, true);
        }
    }
}
