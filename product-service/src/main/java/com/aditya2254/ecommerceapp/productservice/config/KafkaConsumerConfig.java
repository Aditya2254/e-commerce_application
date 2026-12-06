package com.aditya2254.ecommerceapp.productservice.config;

import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class KafkaConsumerConfig {

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, exception) -> new TopicPartition(record.topic() + ".DLT", 0));
        return new DefaultErrorHandler(recoverer, new FixedBackOff(1_000L, 5L));
    }

    @Bean
    public NewTopic orderCreatedDeadLetterTopic() {
        return TopicBuilder.name("orders.created.v1.DLT").partitions(1).replicas(1).build();
    }

    @Bean
    public NewTopic orderCancelledDeadLetterTopic() {
        return TopicBuilder.name("orders.cancelled.v1.DLT").partitions(1).replicas(1).build();
    }

    @Bean
    public NewTopic orderCompletionRequestedDeadLetterTopic() {
        return TopicBuilder.name("orders.completion-requested.v1.DLT").partitions(1).replicas(1).build();
    }
}
