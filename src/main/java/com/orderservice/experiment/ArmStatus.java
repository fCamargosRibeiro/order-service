package com.orderservice.experiment;

import java.time.Instant;

/**
 * Situação de um braço do experimento.
 *
 * @param state           IDLE (listener parado), RUNNING (drenando) ou DRAINED (lag zerou)
 * @param drainSeconds    do start até o lag zerar; nulo enquanto não terminar
 * @param totalEvents     mensagens no tópico (soma dos offsets de fim)
 * @param emptyPartitions partições que não receberam nenhuma mensagem
 * @param maxPartitionLag maior lag entre as partições, na última leitura
 */
public record ArmStatus(String group,
                        String topic,
                        String state,
                        Instant startedAt,
                        Double drainSeconds,
                        long totalLag,
                        long totalEvents,
                        int emptyPartitions,
                        long maxPartitionLag,
                        long processed) {
}
