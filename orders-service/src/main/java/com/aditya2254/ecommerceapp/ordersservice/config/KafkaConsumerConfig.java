package com.aditya2254.ecommerceapp.ordersservice.config;

import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.config.TopicBuilder;
import org.apache.kafka.clients.admin.NewTopic;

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
    public NewTopic inventoryReservedDeadLetterTopic() {
        return TopicBuilder.name("inventory.reserved.v1.DLT").partitions(1).replicas(1).build();
    }

    @Bean
    public NewTopic inventoryRejectedDeadLetterTopic() {
        return TopicBuilder.name("inventory.rejected.v1.DLT").partitions(1).replicas(1).build();
    }

    @Bean
    public NewTopic inventoryCommittedDeadLetterTopic() {
        return TopicBuilder.name("inventory.committed.v1.DLT").partitions(1).replicas(1).build();
    }

    @Bean
    public NewTopic inventoryReleasedDeadLetterTopic() {
        return TopicBuilder.name("inventory.released.v1.DLT").partitions(1).replicas(1).build();
    }
}
