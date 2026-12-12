package com.orderservice.experiment;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * @param concurrency    threads de consumer por braço (a anotação do listener lê a mesma propriedade)
 * @param processingCost custo simulado de cada mensagem, igual para todos os status
 */
@ConfigurationProperties("experiment.consumer")
public record ExperimentProperties(int concurrency, Duration processingCost) {
}
