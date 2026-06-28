package com.ticketagent.mq.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ 配置 — 定义三条业务链路的 Exchange / Queue / Binding。
 *
 * 1. handoff 链路：低置信度 → 创建工单
 * 2. nominate 链路：工单解决 → 生成知识候选
 * 3. ingest 链路：审核通过 → Embedding 入库
 */
@Configuration
public class RabbitMqConfig {

    // ========== Exchange ==========

    public static final String TICKETAGENT_EXCHANGE = "ticketagent.direct";

    @Bean
    public DirectExchange ticketAgentExchange() {
        return new DirectExchange(TICKETAGENT_EXCHANGE, true, false);
    }

    // ========== Handoff 链路（低置信度 → 创建工单）==========

    public static final String HANDOFF_QUEUE = "ticketagent.handoff";
    public static final String HANDOFF_ROUTING_KEY = "handoff";

    @Bean
    public Queue handoffQueue() {
        return QueueBuilder.durable(HANDOFF_QUEUE)
                .withArgument("x-consumer-timeout", 3600000) // 1h 超时
                .build();
    }

    @Bean
    public Binding handoffBinding(Queue handoffQueue, DirectExchange ticketAgentExchange) {
        return BindingBuilder.bind(handoffQueue).to(ticketAgentExchange).with(HANDOFF_ROUTING_KEY);
    }

    // ========== Nominate 链路（工单解决 → 生成知识候选）==========

    public static final String NOMINATE_QUEUE = "ticketagent.nominate";
    public static final String NOMINATE_ROUTING_KEY = "nominate";

    @Bean
    public Queue nominateQueue() {
        return QueueBuilder.durable(NOMINATE_QUEUE)
                .withArgument("x-consumer-timeout", 3600000)
                .build();
    }

    @Bean
    public Binding nominateBinding(Queue nominateQueue, DirectExchange ticketAgentExchange) {
        return BindingBuilder.bind(nominateQueue).to(ticketAgentExchange).with(NOMINATE_ROUTING_KEY);
    }

    // ========== Ingest 链路（审核通过 → Embedding 入库）==========

    public static final String INGEST_QUEUE = "ticketagent.ingest";
    public static final String INGEST_ROUTING_KEY = "ingest";

    @Bean
    public Queue ingestQueue() {
        return QueueBuilder.durable(INGEST_QUEUE)
                .withArgument("x-consumer-timeout", 3600000)
                .build();
    }

    @Bean
    public Binding ingestBinding(Queue ingestQueue, DirectExchange ticketAgentExchange) {
        return BindingBuilder.bind(ingestQueue).to(ticketAgentExchange).with(INGEST_ROUTING_KEY);
    }

    // ========== 消息序列化 ==========

    @Bean
    public MessageConverter jackson2MessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory, MessageConverter messageConverter) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(messageConverter);
        // 消息持久化
        template.setMandatory(true);
        template.setReturnsCallback(returned -> {
            // 消息无法路由时的日志
            System.err.println("Message returned: " + returned.getMessage() +
                    ", replyCode=" + returned.getReplyCode() +
                    ", replyText=" + returned.getReplyText());
        });
        return template;
    }

    @Bean
    public SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            ConnectionFactory connectionFactory, MessageConverter messageConverter) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connectionFactory);
        factory.setMessageConverter(messageConverter);
        factory.setAcknowledgeMode(AcknowledgeMode.MANUAL); // 手动 ACK
        factory.setPrefetchCount(10);
        return factory;
    }
}
