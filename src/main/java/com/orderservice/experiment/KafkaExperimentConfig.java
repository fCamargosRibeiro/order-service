package com.orderservice.experiment;

import com.orderservice.contract.ExperimentTopic;
import com.orderservice.contract.Topics;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(ExperimentProperties.class)
public class KafkaExperimentConfig {

    // Mesmo número de partições e mesma configuração nos dois tópicos
    @Bean
    public KafkaAdmin.NewTopics experimentTopics() {
        return new KafkaAdmin.NewTopics(
                new NewTopic(ExperimentTopic.BALANCED.topicName(), Topics.PARTITIONS, Topics.REPLICATION_FACTOR),
                new NewTopic(ExperimentTopic.BY_TYPE_STATUS.topicName(), Topics.PARTITIONS, Topics.REPLICATION_FACTOR));
    }

    // Usado pelo monitor de drain para ler offsets de fim e offsets commitados de cada group
    @Bean(destroyMethod = "close")
    public AdminClient experimentAdminClient(KafkaAdmin kafkaAdmin) {
        return AdminClient.create(kafkaAdmin.getConfigurationProperties());
    }
}
