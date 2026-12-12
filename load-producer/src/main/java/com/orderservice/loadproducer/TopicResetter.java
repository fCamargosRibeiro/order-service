package com.orderservice.loadproducer;

import com.orderservice.contract.ExperimentTopic;
import com.orderservice.contract.Topics;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.errors.TopicExistsException;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;

/** Apaga e recria os tópicos para cada rodada começar com as 100 partições vazias. */
@Component
@Slf4j
public class TopicResetter {

    private final KafkaAdmin kafkaAdmin;

    public TopicResetter(KafkaAdmin kafkaAdmin) {
        this.kafkaAdmin = kafkaAdmin;
    }

    public void reset(List<ExperimentTopic> topics) throws Exception {
        List<String> names = topics.stream().map(ExperimentTopic::topicName).toList();
        try (AdminClient admin = AdminClient.create(kafkaAdmin.getConfigurationProperties())) {
            Set<String> existing = admin.listTopics().names().get();
            List<String> toDelete = names.stream().filter(existing::contains).toList();
            if (!toDelete.isEmpty()) {
                log.info("Apagando tópicos {}", toDelete);
                admin.deleteTopics(toDelete).all().get();
            }
            for (String name : names) {
                createWhenDeleted(admin, name);
            }
        }
    }

    // A exclusão é assíncrona no broker: tenta criar até o nome ficar livre
    private void createWhenDeleted(AdminClient admin, String name) throws Exception {
        NewTopic topic = new NewTopic(name, Topics.PARTITIONS, Topics.REPLICATION_FACTOR);
        for (int attempt = 1; ; attempt++) {
            try {
                admin.createTopics(List.of(topic)).all().get();
                log.info("Tópico {} criado com {} partições", name, Topics.PARTITIONS);
                return;
            } catch (ExecutionException e) {
                if (!(e.getCause() instanceof TopicExistsException) || attempt == 60) {
                    throw e;
                }
                Thread.sleep(500);
            }
        }
    }
}
