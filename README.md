# order-service — API de ordens de serviço

API REST em Spring Boot que cadastra ordens de serviço, completa o endereço pelo CEP (ViaCEP) e processa as ordens com um job Quartz.

Começou em 2020 como desafio técnico (Spring Boot 2.3 / Java 11, Maven). Hoje está atualizada para **Spring Boot 4.1 / Java 25** e serve de projeto cobaia para testar bibliotecas e POCs de observabilidade (Prometheus, tracing etc.).

O experimento de particionamento no Kafka (chave de alta vs. baixa cardinalidade, protocolo clássico e KIP-848) começou aqui, no PR #1, e foi extraído para o [kafka-partitioning-lab](https://github.com/fCamargosRibeiro/kafka-partitioning-lab).

## Stack

- Java 25, Gradle 9, Spring Boot 4.1 (Spring Framework 7, Jakarta EE 11)
- Spring MVC, Bean Validation, Spring Data JPA + PostgreSQL
- Cliente HTTP declarativo (`@HttpExchange` sobre `RestClient`) para o ViaCEP
- Quartz para o job de processamento
- Actuator + Micrometer com endpoint Prometheus
- springdoc-openapi (Swagger UI)
- JUnit 5, Mockito, AssertJ, H2 nos testes de repositório

## O que tem dentro

- **`POST /v1/service-orders`**: valida a entrada (nome, documento, CEP, tipo de contato), busca o logradouro no ViaCEP e grava a ordem com status `OPEN`.
- **Job Quartz** (`ProcessingJob`): lê as ordens e aplica um processador por status (`OPEN`, `CLOSED`, `WAITING_APPROVAL`), uma estratégia por classe em `processor/`.
- **Tratamento de erros** centralizado em `ExceptionHandlerController`, com resposta padronizada e erros por campo.
- A entidade é mapeada no schema `ORDER_OWNER`, criado pelo Hibernate na subida.

## Como rodar

Pré-requisitos: Docker. O JDK 25 é baixado pelo Gradle (toolchain) se não estiver instalado.

```bash
export DB_PASSWORD=postgres        # escolha a sua; nada de senha no repositório
docker compose up -d               # sobe o PostgreSQL
./gradlew bootRun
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

## Testes

```bash
./gradlew test   # unitários (Mockito) + repositório com H2 em memória
```
