package com.aditya2254.ecommerceapp.productservice.outbox;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class OutboxPublisher {

    private static final org.apache.commons.logging.Log log =
            org.apache.commons.logging.LogFactory.getLog(OutboxPublisher.class);

    private final OutboxEventRepository repository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    public OutboxPublisher(OutboxEventRepository repository, KafkaTemplate<String, String> kafkaTemplate) {
        this.repository = repository;
        this.kafkaTemplate = kafkaTemplate;
    }

    // Run every second to drain small batches; adjust as needed
    @Scheduled(fixedDelayString = "1000")
    public void publishPending() {
        List<OutboxEvent> events = repository.findTop50ByStatusInOrderByCreatedAtAsc(
                List.of(OutboxStatus.PENDING, OutboxStatus.FAILED));
        for (OutboxEvent e : events) {
            try {
                kafkaTemplate
                        .send(e.getTopic(), e.getAggregateId(), e.getPayload())
                        .get(5, java.util.concurrent.TimeUnit.SECONDS);
                e.markSent();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                e.markForRetry(ex.getMessage());
                log.error("Interrupted while publishing outbox event " + e.getId(), ex);
                break;
            } catch (Exception ex) {
                e.markForRetry(ex.getMessage());
                log.error("Failed publishing outbox event " + e.getId() + " to " + e.getTopic(), ex);
            }
        }
        if (!events.isEmpty()) {
            repository.saveAll(events);
        }
    }
}
