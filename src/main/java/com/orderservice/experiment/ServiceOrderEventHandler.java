package com.orderservice.experiment;

import com.orderservice.contract.ExperimentTopic;
import com.orderservice.contract.ServiceOrderEvent;
import com.orderservice.processor.ProcessesServiceOrder;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Processa um evento: aplica o custo simulado e despacha para o processor do status.
 * O custo vale para todo evento, inclusive os status sem processor (PROCESSING, PAUSED, READY_RUN),
 * para nenhum braço ganhar mensagens "de graça".
 */
@Component
@Slf4j
public class ServiceOrderEventHandler {

    private final List<ProcessesServiceOrder> processors;
    private final ExperimentMetrics metrics;
    private final Duration processingCost;

    public ServiceOrderEventHandler(List<ProcessesServiceOrder> processors,
                                    ExperimentMetrics metrics,
                                    ExperimentProperties properties) {
        this.processors = processors;
        this.metrics = metrics;
        this.processingCost = properties.processingCost();
    }

    public void handle(ExperimentTopic topic, ConsumerRecord<String, ServiceOrderEvent> record) {
        ServiceOrderEvent event = record.value();
        simulateWork();
        processors.stream()
                .filter(processor -> processor.supports(event.statusType()))
                .findFirst()
                .ifPresent(processor -> processor.handle(event));
        metrics.recordProcessed(topic, record.partition(), event);
    }

    private void simulateWork() {
        if (processingCost.isZero()) {
            return;
        }
        try {
            Thread.sleep(processingCost);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
