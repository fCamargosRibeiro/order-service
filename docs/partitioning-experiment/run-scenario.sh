#!/usr/bin/env bash
# Roda uma rodada do experimento de particionamento e grava o resultado em docs/partitioning-experiment/results.
#
# Uso:
#   [GROUP_PROTOCOL=classic|consumer] [BATTERY=nome] docs/partitioning-experiment/run-scenario.sh <threads> <uniform|skewed> [segundos_para_2a_instancia]
#
# Pré-requisitos: docker compose up -d (Kafka, Postgres, Prometheus) e o jar do order-service (gerado se faltar).
# Para medir o KIP-848 com o heartbeat padrão do Kafka, suba o broker com KIP848_HEARTBEAT_MS=5000.
set -u
THREADS=$1; DIST=$2; REBALANCE=${3:-}
HERE=$(cd "$(dirname "$0")" && pwd)
ROOT=$(cd "$HERE/../.." && pwd)
PROTO=${GROUP_PROTOCOL:-classic}
BATTERY=${BATTERY:-$PROTO}
SCENARIO="${THREADS}-${DIST}${REBALANCE:+-rebalance}"
RESULTS="$HERE/results/$BATTERY/$SCENARIO"
LOGS="$HERE/logs/$BATTERY/$SCENARIO"
JAR="$ROOT/build/libs/order-service-0.0.1-SNAPSHOT.jar"
mkdir -p "$RESULTS" "$LOGS"
cd "$ROOT"
export DB_PASSWORD=${DB_PASSWORD:-postgres} PROCESSING_COST=${PROCESSING_COST:-5ms} CONCURRENCY=$THREADS \
       GROUP_PROTOCOL=$PROTO SHUTDOWN_ENDPOINT=unrestricted MSYS_NO_PATHCONV=1

[ -f "$JAR" ] || ./gradlew -q :bootJar

# Membros ativos nos dois groups. Uma rodada só começa com os groups vazios: consumers de um processo morto
# à força ficam no group até o session timeout (45 s) e distorcem a medição.
members() {
  local total=0
  for g in order-service.balanced order-service.by-type-status; do
    n=$(docker compose exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 \
        --describe --group "$g" --members 2>/dev/null | grep -cE "^$g ")
    total=$((total + n))
  done
  echo $total
}
for i in $(seq 1 60); do [ "$(members)" -eq 0 ] && break; sleep 2; done
echo "membros no group antes da rodada: $(members)" > "$RESULTS/producer.txt"

# 1. Pré-carga (recria os tópicos)
./gradlew -q :load-producer:bootRun --args="--events=100000 --distribution=$DIST" 2>&1 \
  | grep -E "partições usadas" | sed 's/^.*: //' >> "$RESULTS/producer.txt"

# 2. Consumers parados; 3. start dos dois braços
java -jar "$JAR" > "$LOGS/app1.log" 2>&1 &
until curl -sf localhost:8080/actuator/health >/dev/null; do sleep 1; done
sleep 2
curl -s -X POST "localhost:8080/experiment/start?group=both" >/dev/null
START=$(date +%s); APP2=""
while true; do
  sleep 2
  if [ -n "$REBALANCE" ] && [ -z "$APP2" ] && [ $(( $(date +%s) - START )) -ge "$REBALANCE" ]; then
    SERVER_PORT=8081 java -jar "$JAR" > "$LOGS/app2.log" 2>&1 & APP2=started
    until curl -sf localhost:8081/actuator/health >/dev/null; do sleep 1; done
    curl -s -X POST "localhost:8081/experiment/start?group=both" >/dev/null
    echo "segunda instância ligada em t+$(( $(date +%s) - START ))s" >> "$RESULTS/producer.txt"
  fi
  curl -s localhost:8080/experiment/status | grep -q '"state":"RUNNING"' || break
  [ $(( $(date +%s) - START )) -gt 600 ] && echo TIMEOUT && break
done

# Resultado: status de cada braço e mensagens processadas por thread (instância, thread, total)
curl -s localhost:8080/experiment/status > "$RESULTS/status.json"
for port in 8080 8081; do
  curl -sf localhost:$port/actuator/prometheus 2>/dev/null | grep -E '^spring_kafka_listener_seconds_count\{' \
    | sed -E 's/.*name="([^"]*)".*result="([^"]*)".* ([0-9.E]+)$/\1 \2 \3/' \
    | awk -v p=$port '$2=="success"{printf "%s %s %d\n", p, $1, $3}'
done | sort -k2,2V > "$RESULTS/threads.txt"

# Encerramento gracioso: os consumers saem do group antes de a JVM terminar
for port in 8080 8081; do curl -s -X POST localhost:$port/actuator/shutdown >/dev/null 2>&1; done
for port in 8080 8081; do while curl -s -o /dev/null localhost:$port/actuator/health; do sleep 1; done; done

echo "== $BATTERY: $SCENARIO"
cat "$RESULTS/producer.txt"
grep -oE '"group":"[^"]*"|"drainSeconds":[^,]*|"assignmentSettledSeconds":[^,]*' "$RESULTS/status.json" | sed 's/"//g' | paste -sd' '
