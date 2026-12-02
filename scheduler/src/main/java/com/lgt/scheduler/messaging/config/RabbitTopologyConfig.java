package com.lgt.scheduler.messaging.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 结果链路 MQ 拓扑：业务交换机 -> 业务队列（绑定死信）-> 死信交换机 -> 死信队列。
 * 全部 durable，由 RabbitAdmin 在连接建立后幂等声明，MQ 重启后自动重建。
 *
 * @author lgt
 */
@Configuration
public class RabbitTopologyConfig {

    /** 结果事件交换机 */
    public static final String RESULT_EXCHANGE = "crawler.result.exchange";

    /** 结果事件队列 */
    public static final String RESULT_QUEUE = "crawler.result.queue";

    /** 结果事件路由键 */
    public static final String RESULT_ROUTING_KEY = "crawler.result.ready";

    /** 结果事件死信交换机 */
    public static final String RESULT_DLX = "crawler.result.dlx";

    /** 结果事件死信队列 */
    public static final String RESULT_DLQ = "crawler.result.dlq";

    /** 死信路由键 */
    public static final String RESULT_DEAD_ROUTING_KEY = "crawler.result.dead";

    @Bean
    public Declarables resultTopology() {
        TopicExchange exchange = new TopicExchange(RESULT_EXCHANGE, true, false);
        Queue queue = QueueBuilder.durable(RESULT_QUEUE)
                .deadLetterExchange(RESULT_DLX)
                .deadLetterRoutingKey(RESULT_DEAD_ROUTING_KEY)
                .build();
        DirectExchange dlx = new DirectExchange(RESULT_DLX, true, false);
        Queue dlq = QueueBuilder.durable(RESULT_DLQ).build();
        Binding binding = BindingBuilder.bind(queue).to(exchange).with(RESULT_ROUTING_KEY);
        Binding deadBinding = BindingBuilder.bind(dlq).to(dlx).with(RESULT_DEAD_ROUTING_KEY);
        return new Declarables(exchange, queue, dlx, dlq, binding, deadBinding);
    }

    /**
     * 消息体本身就是 JSON 字符串，消费端按 JSON 解析；
     * 统一使用项目 ObjectMapper，保证时间字段格式与 HTTP 接口一致。
     */
    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }
}