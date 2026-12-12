# order-service — API de ordens de serviço

API REST em Spring Boot que cadastra ordens de serviço, completa o endereço pelo CEP (ViaCEP) e processa as ordens. Também hospeda um [experimento de particionamento no Kafka](#experimento-particionamento-no-kafka).

Começou em 2020 como desafio técnico (Spring Boot 2.3 / Java 11, Maven). Hoje está atualizada para **Spring Boot 4.1 / Java 25** e serve de projeto cobaia para testar bibliotecas e POCs de observabilidade (Prometheus, tracing etc.).

## Stack

- Java 25, Gradle 9, Spring Boot 4.1 (Spring Framework 7, Jakarta EE 11)
- Spring MVC, Bean Validation, Spring Data JPA + PostgreSQL
- Cliente HTTP declarativo (`@HttpExchange` sobre `RestClient`) para o ViaCEP
- Quartz para o job de processamento (desligado por padrão; `QUARTZ_ENABLED=true` liga)
- Spring Kafka 4.1 (Kafka 4.1 em modo KRaft) para o experimento de particionamento
- Actuator + Micrometer com endpoint Prometheus
- springdoc-openapi (Swagger UI)
- JUnit 5, Mockito, AssertJ, H2 nos testes de repositório, Testcontainers (Kafka) no teste de integração do experimento
- Prometheus e Grafana no `compose.yaml`

## O que tem dentro

- **`POST /v1/service-orders`**: valida a entrada (nome, documento, CEP, tipo de contato), busca o logradouro no ViaCEP e grava a ordem com status `OPEN`.
- **Job Quartz** (`ProcessingJob`): lê as ordens e aplica um processador por status (`OPEN`, `CLOSED`, `WAITING_APPROVAL`), uma estratégia por classe em `processor/`.
- **Tratamento de erros** centralizado em `ExceptionHandlerController`, com resposta padronizada e erros por campo.
- A entidade é mapeada no schema `ORDER_OWNER`, criado pelo Hibernate na subida.

## Como rodar

Pré-requisitos: Docker. O JDK 25 é baixado pelo Gradle (toolchain) se não estiver instalado.

```bash
export DB_PASSWORD=postgres        # escolha a sua; nada de senha no repositório
docker compose up -d               # sobe PostgreSQL, Kafka, Prometheus e Grafana
./gradlew :bootRun                 # só o order-service (sem o ":" o Gradle roda o bootRun de todos os módulos)
```

Variáveis aceitas: `DB_URL` (padrão `jdbc:postgresql://localhost:5432/serviceorderdb`), `DB_USERNAME` (padrão `postgres`) e `DB_PASSWORD` (obrigatória).

Exemplo de chamada:

```bash
curl -i -X POST localhost:8080/v1/service-orders \
  -H 'Content-Type: application/json' \
  -d '{"customerName":"Felipe","taxIdNumber":"08901432692","postalCode":"91370170",
       "contactType":"PHONE","contact":"+55999999999",
       "serviceOrderType":"CORRECTIVE_MAINTENANCE","jobDescription":"Troca de lâmpadas do corredor"}'
```

## Endpoints úteis

| O quê | URL |
|---|---|
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI (JSON) | http://localhost:8080/v3/api-docs |
| Health | http://localhost:8080/actuator/health |
| Métricas Prometheus | http://localhost:8080/actuator/prometheus |
| Status do experimento | http://localhost:8080/experiment/status |
| Prometheus | http://localhost:9090 |
| Grafana (dashboard do experimento) | http://localhost:3000/d/partitioning-experiment |

## Testes

```bash
./gradlew test   # unitários, repositório com H2 e, se o Docker estiver rodando, integração com Kafka (Testcontainers)
```

## Experimento: particionamento no Kafka

**Pergunta:** com a mesma configuração de consumer, quanto custa particionar por uma chave de baixa cardinalidade?

Dois tópicos idênticos, `service-orders.balanced` e `service-orders.by-type-status`, cada um com 100 partições e seu próprio consumer group. O producer publica **os mesmos eventos** nos dois. Só a chave muda:

| Braço | Chave | Chaves distintas | Partições ocupadas |
|---|---|---|---|
| `balanced` | id da ordem (UUID) | uma por evento | 100 de 100 |
| `by-type-status` | `tipo:status` | 5 tipos × 6 status = 30 | **29 de 100** (duas chaves colidem) |

As 29 partições não são estimativa: o `PartitionOccupancyTest` faz a mesma conta do partitioner do producer (murmur2 da chave, módulo 100). As outras 71 partições nunca recebem mensagem, e a thread de consumer que só fica com partições vazias passa o drain parada.

Do lado do consumer, os dois braços são iguais: mesma `concurrency`, `max.poll.records=100`, `CooperativeStickyAssignor`, ack `BATCH` e o mesmo handler. O handler paga um custo simulado por mensagem (`PROCESSING_COST`, padrão 5 ms) e despacha o evento para o `ProcessesServiceOrder` do status, sem ir ao banco.

Os dados brutos de cada rodada, uma tabela consolidada (CSV), as evidências de log e o script que reproduz as rodadas estão em [`docs/partitioning-experiment/`](docs/partitioning-experiment/README.md).

### Módulos

- `event-contract`: o `ServiceOrderEvent`, os nomes dos tópicos e as duas estratégias de chave (`ExperimentTopic`).
- `load-producer`: app de linha de comando que recria os tópicos, publica a carga nos dois e imprime a ocupação das partições.
- `order-service` (raiz): os dois `@KafkaListener` sobem **parados**. `POST /experiment/start` liga os listeners e marca o instante zero. Um monitor lê os offsets pelo AdminClient a cada 500 ms e registra o tempo até o lag do group zerar.

### Como rodar uma rodada

```bash
export DB_PASSWORD=postgres
docker compose up -d

# 1. Pré-carga, com o order-service parado. Recria os tópicos, então cada rodada começa do zero.
./gradlew :load-producer:bootRun --args="--events=100000 --distribution=uniform"

# 2. Consumers (os listeners sobem parados)
CONCURRENCY=10 PROCESSING_COST=5ms ./gradlew :bootRun

# 3. Liga os dois braços ao mesmo tempo e acompanha
curl -X POST "localhost:8080/experiment/start?group=both"
curl -s localhost:8080/experiment/status
```

Acompanhe pelo dashboard em http://localhost:3000/d/partitioning-experiment: tempo de drain, partições vazias, lag total e por partição, throughput por braço e **por thread**, e mensagens processadas por partição. Para a próxima rodada, pare o order-service e repita a partir do passo 1.

Parâmetros do producer: `--events` (padrão 100000), `--distribution=uniform|skewed`, `--target=both|balanced|by-type-status`, `--reset-topics` (padrão `true`) e `--seed` (padrão 42). A distribuição `skewed` sorteia 60% `OPEN`, 20% `PROCESSING` e 5% para cada um dos outros status. O tipo é sempre uniforme.

Parâmetros do order-service:
- `CONCURRENCY` (padrão 10).
- `PROCESSING_COST` (padrão `5ms`).
- `GROUP_PROTOCOL`: `classic` (padrão) ou `consumer`, o protocolo do KIP-848.
- `KAFKA_BOOTSTRAP_SERVERS` (padrão `localhost:9092`).
- `SHUTDOWN_ENDPOINT=unrestricted`: libera o `POST /actuator/shutdown`.

**Encerre o order-service de forma graciosa entre rodadas.** Use Ctrl+C ou o `/actuator/shutdown`, nunca kill forçado. Um processo morto à força não tira os consumers do group, e eles ficam como membros "fantasmas" até o `session.timeout` (45 s), segurando partições. A rodada seguinte mede esse tempo como se fosse rebalance. Antes de começar, confira que os groups estão vazios:

```bash
docker compose exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 \
  --describe --group order-service.balanced --members
```

### Cenários

Cada cenário rodou uma vez, na mesma máquina, com os dois braços ao mesmo tempo na mesma JVM, 100 mil eventos e 5 ms por mensagem. Entre duas rodadas idênticas, o drain variou até ~10% (99,7 s e 88,4 s no `by-type-status`, protocolo clássico, 10 threads, uniforme). Os números servem para comparar braços e protocolos, não como benchmark absoluto.

A coluna "estabilização" vai do start até a última mudança de atribuição de partições nesta instância. Ela é registrada por um rebalance listener e aparece em `assignmentSettledSeconds` no `/experiment/status`.

**1. Drain com pré-carga, protocolo clássico** (`CooperativeStickyAssignor`):

| Threads | Distribuição | Drain `balanced` (s) | Drain `by-type-status` (s) | Estabilização `balanced` / `by-type-status` (s) | Thread mais carregada `balanced` / `by-type-status` | Threads ociosas `by-type-status` |
|---|---|---|---|---|---|---|
| 10 | uniform | 53,7 | 88,4 | 0,4 / 6,6 | 10.082 / 16.794 | 0 de 10 |
| 10 | skewed | 53,3 | 100,2 | 0,3 / 0,2 | 10.082 / 19.038 | 0 de 10 |
| 50 | uniform | 12,3 | 43,6 | 0,8 / 8,5 | 2.113 / 6.756 | 22 de 50 |
| 50 | skewed | 12,3 | 70,0 | 0,8 / 1,0 | 2.113 / 13.177 | 25 de 50 |

A conta de piso (custo × mensagens da thread mais carregada) explica os números:

- `balanced`: cada thread recebe 100/N partições com cerca de 1.000 mensagens. O piso é de ~50 s com 10 threads e ~10,6 s com 50, e o drain medido fica 5 a 15% acima.
- `by-type-status` uniforme: cada chave tem cerca de 3.300 mensagens, e a partição com duas chaves tem 6.731. Como uma partição é atendida por uma thread só, **o piso é de ~34 s com qualquer número de threads.**
- `by-type-status` enviesado: a chave `tipo:OPEN` mais cheia tem 12.133 mensagens. **O piso é de ~61 s com qualquer número de threads.**

Com 10 threads, o `by-type-status` fica acima desse piso porque algumas threads somam várias partições quentes: a mais carregada recebeu 16.794 mensagens, contra ~10 mil por thread no `balanced`. Com 50 threads, o `balanced` cai de 53 s para 12 s. O `by-type-status` cai só até a partição mais cheia, e metade das threads não recebe nenhuma mensagem.

**2. Drain com pré-carga, protocolo do KIP-848** (`GROUP_PROTOCOL=consumer`, assignor `uniform` do broker). Rodei duas vezes: com o heartbeat padrão do broker (5 s) e com 1 s. O `compose.yaml` sobe com 1 s; para reproduzir o padrão, use `KIP848_HEARTBEAT_MS=5000 docker compose up -d kafka`.

| Threads | Distribuição | Drain `balanced` (s), heartbeat 5 s → 1 s | Drain `by-type-status` (s), heartbeat 5 s → 1 s | Estabilização (s), heartbeat 5 s → 1 s | Thread mais carregada `by-type-status` (5 s / 1 s) | Threads ociosas `by-type-status` (1 s) |
|---|---|---|---|---|---|---|
| 10 | uniform | 68,8 → 58,2 | 118,8 → 92,9 | 10,3 → 3,8 | 19.805 / 16.730 | 0 de 10 |
| 10 | skewed | 68,8 → 58,8 | 155,6 → 137,0 | 10,4 → 3,7 | 26.906 / 25.127 | 0 de 10 |
| 50 | uniform | 27,1 → 16,0 | 69,4 → 57,8 | 11,4 → 5,2 | 10.101 / 10.101 | 27 de 50 |
| 50 | skewed | 26,9 → 16,4 | 100,7 → 89,0 | 11,2 → 6,8 | 16.017 / 15.947 | 25 de 50 |

No protocolo novo, a primeira consumer a entrar recebe as 100 partições, e o broker redistribui aos poucos. A atribuição chega ao cliente na resposta do heartbeat, e mover uma partição custa pelo menos dois ciclos: revogar no dono antigo e atribuir ao novo. Com o padrão de 5 s (`group.consumer.heartbeat.interval.ms` e `group.consumer.min.heartbeat.interval.ms`), o group levou sempre ~10–11 s para estabilizar. Com 1 s, levou de 3,7 a 6,8 s. Cada segundo de estabilização aparece no drain do `balanced`: com 50 threads, ele caiu de 27,1 s para 16,0 s, mas continua acima dos 12,3 s do clássico, que estabiliza em menos de 1 s.

O `by-type-status` ficou pior que no clássico nas duas configurações, porque o assignor do broker também não conhece a carga das partições. O padrão se repetiu nas duas baterias: com 50 threads e distribuição uniforme, a thread mais carregada recebeu 10.101 mensagens nas duas. Com estas 29 partições ocupadas, o assignor `uniform` junta partições quentes na mesma thread com mais frequência que o `CooperativeStickyAssignor`: 25.127 mensagens na thread mais carregada com 10 threads e distribuição enviesada, contra 19.038 no clássico.

**3. Rebalance no meio do drain.** Durante a rodada, suba uma segunda instância e ligue os listeners nela:

```bash
SERVER_PORT=8081 CONCURRENCY=10 ./gradlew :bootRun
curl -X POST "localhost:8081/experiment/start?group=both"
```

O Prometheus já raspa a porta 8081. O tempo de drain vale o medido pela instância 8080, que marcou o instante zero. Resultado com 10 threads, distribuição uniforme e a segunda instância (mais 10 threads) ligada em t+26–27 s:

| Protocolo | Braço | Sem a 2ª instância (s) | Com a 2ª instância (s) | Mensagens 8080 / 8081 |
|---|---|---|---|---|
| clássico | `balanced` | 53,7 | 55,2 | 54.000 / 46.000 |
| clássico | `by-type-status` | 88,4 | 71,2 | 60.632 / 39.368 |
| KIP-848, heartbeat 5 s | `balanced` | 68,8 | 63,5 | 69.474 / 30.526 |
| KIP-848, heartbeat 5 s | `by-type-status` | 118,8 | 94,7 | 68.643 / 31.357 |
| KIP-848, heartbeat 1 s | `balanced` | 58,2 | 54,5 | 66.820 / 33.180 |
| KIP-848, heartbeat 1 s | `by-type-status` | 92,9 | 79,0 | 69.043 / 30.957 |

No clássico, o `balanced` **não ganhou nada**. Pelo Prometheus, a instância 8080 parou de processar logo depois do rebalance, com exatamente 54.000 mensagens, e a 8081 fez sozinha as 46.000 restantes. O motivo está no log. O `CooperativeStickyAssignor` deixou cada consumer da 8080 com metade das partições que já tinha (por exemplo, a consumer 1 ficou com 0, 10, 20, 30 e 40) e entregou a outra metade para a instância nova. Só que o assignor não olha o lag: a consumer drena as partições mais ou menos uma de cada vez, e as que ficaram com ela já estavam vazias. Todo o backlog foi para a instância nova, e a capacidade total não mudou. O `by-type-status` ganhou porque as partições quentes se espalharam por 20 threads (a thread mais carregada caiu de 16.794 para 10.151 mensagens).

No KIP-848, a segunda instância recebeu menos trabalho (~30% das mensagens), e os dois braços ganharam um pouco nas duas configurações de heartbeat. Mesmo assim, com 20 threads o `balanced` só chegou ao tempo do clássico com 10 (54,5 s contra 53,7 s).

### Conclusão

1. **Chave de baixa cardinalidade desperdiça partições, e o desperdício não se resolve com threads.** Tipo+status gera 30 chaves, que ocupam 29 das 100 partições. Com 50 threads, metade fica sem nenhuma mensagem. No protocolo clássico, o drain do `by-type-status` foi 1,6 a 1,9 vez o do `balanced` com 10 threads, e 3,5 a 5,7 vezes com 50 threads (43,6 s e 70,0 s contra 12,3 s).
2. **O piso é a partição mais cheia.** Uma partição é atendida por uma thread só. Com 5 ms por mensagem, a partição com duas chaves (6.731 mensagens) segura o drain uniforme em ~34 s, e a chave `tipo:OPEN` mais cheia (12.133 mensagens) segura o enviesado em ~61 s, com qualquer número de threads. Com distribuição real, que é enviesada, a chave de baixa cardinalidade vira hot partition.
3. **Com chave de alta cardinalidade, o paralelismo escala.** O `balanced` caiu de 53 s para 12 s ao passar de 10 para 50 threads, perto do piso teórico.
4. **Nenhum assignor olha lag ou carga.** No rebalance clássico, o assignor manteve as partições já drenadas na instância antiga e passou o backlog inteiro para a nova: o braço balanceado não acelerou. O assignor do broker, no KIP-848, também distribui partições sem saber quais são quentes.
5. **O KIP-848 foi mais lento que o clássico neste experimento, e o heartbeat do broker é a alavanca.** No protocolo novo, a atribuição avança a cada heartbeat. Com o padrão de 5 s, o group levou ~10 s para se formar. Com 1 s, levou ~4–7 s, e o drain do `balanced` com 50 threads caiu de 27,1 s para 16,0 s. Ainda ficou atrás dos 12,3 s do clássico, que estabiliza em menos de 1 s. Os ganhos do protocolo novo (rebalance sem barreira global, menos impacto em groups grandes que mudam com frequência) não aparecem num group pequeno que se forma uma vez para um drain curto. Heartbeat menor também significa mais requisições ao coordenador do group, então reduzi-lo é uma escolha de custo, não um padrão a copiar sem pensar.
6. **Na prática:** use uma chave de alta cardinalidade (como o id da entidade) quando só precisa de ordem por entidade, que é o caso das ordens de serviço. Uma chave por categoria (tipo, status) só se justifica se a ordem por categoria for requisito, e ela fixa um teto de paralelismo igual ao número de categorias. A chave tipo+status também não garante ordem por ordem de serviço, porque a mesma ordem muda de chave quando muda de status.

**Erro de método corrigido:** a primeira versão destes resultados encerrava a aplicação com kill forçado entre rodadas. Os consumers "fantasmas" seguravam o group até o session timeout, e as rodadas de 50 threads mediram 23 a 28 s de "formação do group", que levaram a uma conclusão errada sobre o custo de muitos consumers. Todos os números acima foram refeitos com encerramento gracioso e com os groups conferidos vazios antes de cada rodada.
