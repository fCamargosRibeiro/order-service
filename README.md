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

Parâmetros do order-service: `CONCURRENCY` (padrão 10), `PROCESSING_COST` (padrão `5ms`) e `KAFKA_BOOTSTRAP_SERVERS` (padrão `localhost:9092`).

### Cenários

**1. Drain com pré-carga.** 100 mil eventos, 5 ms por mensagem:

| Threads | Distribuição | Drain `balanced` (s) | Drain `by-type-status` (s) | Partições vazias (`by-type-status`) | Threads ociosas (`by-type-status`) | Mensagens na thread mais carregada (`balanced` / `by-type-status`) |
|---|---|---|---|---|---|---|
| 10 | uniform | 55,6 | 99,7 | 71 | 0 de 10 | 10.082 / 16.829 |
| 10 | skewed | 53,4 | 99,8 | 71 | 0 de 10 | 10.082 / 19.038 |
| 50 | uniform | 35,2 | 59,3 | 71 | 25 de 50 | 2.113 / 6.766 |
| 50 | skewed | 40,4 | 98,0 | 71 | 25 de 50 | 2.113 / 13.177 |

O drain é medido do `POST /experiment/start` até o lag zerar, então inclui o tempo de formação do consumer group. Com 50 consumers por group esse tempo deixou de ser desprezível. A tabela abaixo separa as duas fases. A formação vai do start até o último `Successfully joined group` no log, e o restante é o drain com o group já estável:

| Threads | Distribuição | Formação `balanced` / `by-type-status` (s) | Drain estável `balanced` (s) | Drain estável `by-type-status` (s) | Piso `by-type-status` (thread mais carregada × 5 ms) |
|---|---|---|---|---|---|
| 10 | uniform | 0,1 / 6,8 | 55,5 | 92,9 | 84,1 |
| 10 | skewed | 0,1 / 0,2 | 53,3 | 99,6 | 95,2 |
| 50 | uniform | 23,2 / 23,4 | 12,0 | 35,9 | 33,8 |
| 50 | skewed | 28,2 / 28,5 | 12,2 | 69,5 | 65,9 |

Cada cenário rodou uma vez, na mesma máquina, com os dois braços ao mesmo tempo na mesma JVM. Os números servem para comparar os braços entre si, não como benchmark absoluto.

Antes de medir, a conta de piso (custo × mensagens na fila mais longa que uma única thread precisa atravessar):

- `balanced`: cada thread recebe 100/N partições com cerca de 1.000 mensagens cada. O piso fica em torno de 50 s com 10 threads e 10 s com 50 threads, e cai à medida que se adicionam threads.
- `by-type-status` uniforme: cada chave tem cerca de 3.300 mensagens. A partição com duas chaves tem cerca de 6.700, e uma partição é atendida por uma thread só. **O piso é de cerca de 33 s, com qualquer número de threads.**
- `by-type-status` enviesado: cada chave `tipo:OPEN` tem 12% dos eventos, cerca de 12.000 mensagens. **O piso é de cerca de 60 s, com qualquer número de threads.**

Na rodada de 10 threads com distribuição uniforme, cada thread do `balanced` processou cerca de 10 mil mensagens (de 9.917 a 10.082). No `by-type-status`, a carga por thread foi de 800 (thread 8) a 16.829 (thread 7). Pela conta de custo, 16.829 × 5 ms = 84 s, e o drain medido foi de 99,7 s. O overhead além do custo simulado é parecido nos dois braços: 55,6 s medidos contra 50 s de custo no `balanced`.

Com 10 threads, o `by-type-status` fica acima do piso das partições porque algumas threads somam várias partições quentes. Com 50 threads aparece o efeito central. Na fase estável, o `balanced` cai de ~55 s para ~12 s. O `by-type-status` só cai até a partição mais cheia: 35,9 s no uniforme e 69,5 s no enviesado. Metade das threads (25 de 50) não recebe nenhuma mensagem.

**2. Rebalance no meio do drain.** Durante a rodada, suba uma segunda instância e ligue os listeners nela:

```bash
SERVER_PORT=8081 CONCURRENCY=10 ./gradlew :bootRun
curl -X POST "localhost:8081/experiment/start?group=both"
```

O Prometheus já raspa a porta 8081. O tempo de drain vale o medido pela instância 8080, que marcou o instante zero.

Resultado com 10 threads, distribuição uniforme e a segunda instância (mais 10 threads) ligada em t+26 s:

| | Sem a 2ª instância (s) | Com a 2ª instância (s) |
|---|---|---|
| `balanced` | 55,6 | 55,9 |
| `by-type-status` | 99,7 | 71,9 |

O `balanced` **não ganhou nada**. Pelo Prometheus, a instância 8080 parou de processar logo depois do rebalance, com 54.000 mensagens, e a 8081 fez sozinha as 46.000 restantes. O motivo está no log. O `CooperativeStickyAssignor` deixou cada consumer da 8080 com metade das partições que já tinha (por exemplo, a consumer 1 ficou com 0, 10, 20, 30 e 40) e entregou a outra metade para a instância nova. Só que o assignor não olha o lag: a consumer drena as partições mais ou menos uma de cada vez, e as que ficaram com ela já estavam vazias. Todo o backlog foi para a instância nova, e a capacidade total não mudou.

O `by-type-status` ganhou porque as partições quentes ficaram espalhadas por 20 threads: a thread mais carregada caiu de 16.829 para 10.151 mensagens.

### Conclusão

1. **Chave de baixa cardinalidade desperdiça partições, e o desperdício não se resolve com threads.** Tipo+status gera 30 chaves, que ocupam 29 das 100 partições. Com 50 threads, 25 ficam sem nenhuma mensagem. Na fase estável, o drain do `by-type-status` foi 3 vezes o do `balanced` com distribuição uniforme (35,9 s contra 12,0 s) e 5,7 vezes com distribuição enviesada (69,5 s contra 12,2 s).
2. **O piso é a partição mais cheia.** Uma partição é atendida por uma thread só. Com 5 ms por mensagem, a partição com duas chaves (6.731 mensagens) segura o drain uniforme em ~34 s, e a chave `tipo:OPEN` mais cheia (12.133 mensagens) segura o enviesado em ~61 s, com qualquer número de threads. Com distribuição real, que é enviesada, a chave de baixa cardinalidade vira hot partition.
3. **Muitos consumers custam caro para formar o group.** Com 50 consumers por group (100 na mesma JVM), o protocolo cooperativo levou de 6 a 11 gerações de rebalance e 23 a 28 s até estabilizar. Num drain de pré-carga, isso pesa mais que o ganho de threads: o drain bruto do `balanced` caiu só de 55,6 s para 35,2 s. Próximo passo natural: repetir com o novo protocolo de consumer group (KIP-848, `group.protocol=consumer`).
4. **O rebalance não leva o lag em conta.** Subir uma instância no meio do drain não acelerou o braço balanceado: o assignor manteve as partições já drenadas e passou o backlog inteiro para a instância nova.
5. **Na prática:** use uma chave de alta cardinalidade (como o id da entidade) quando só precisa de ordem por entidade, que é o caso das ordens de serviço. Uma chave por categoria (tipo, status) só se justifica se a ordem por categoria for requisito, e ela fixa um teto de paralelismo igual ao número de categorias. A chave tipo+status também não garante ordem por ordem de serviço, porque a mesma ordem muda de chave quando muda de status.
