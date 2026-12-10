#!/bin/bash
# PASO 2: crea ec2-kafka (3 ZooKeeper + 3 brokers + Kafka UI) y ec2-mq (clúster RabbitMQ de 2 nodos).
set -euo pipefail
source ~/p360/infra/aws/lib.sh
if [ -z "${KAFKA_ID:-}" ]; then save KAFKA_ID "$(lanzar ec2-kafka t3.large "$SG_KAFKA" kafka)"; fi
if [ -z "${MQ_ID:-}" ];    then save MQ_ID    "$(lanzar ec2-mq    t3.medium "$SG_MQ" mq)"; fi
aws ec2 wait instance-running --instance-ids "$KAFKA_ID" "$MQ_ID"
save KAFKA_HOST "$(ip_de "$KAFKA_ID" PrivateIpAddress)"; save KAFKA_PUB "$(ip_de "$KAFKA_ID" PublicIpAddress)"
save MQ_HOST    "$(ip_de "$MQ_ID" PrivateIpAddress)";    save MQ_PUB    "$(ip_de "$MQ_ID" PublicIpAddress)"
echo "ec2-kafka: privada $KAFKA_HOST  pública $KAFKA_PUB"
echo "ec2-mq:    privada $MQ_HOST  pública $MQ_PUB"
echo "Instalan Docker y levantan los compose solas (~5 min). Cuando quieras ver si ya están listas:"
echo "  curl -s -o /dev/null -w 'Kafka UI: %{http_code}\n' http://$KAFKA_PUB:8080/    # 200 o 302 = lista"
echo "  curl -s -o /dev/null -w 'RabbitMQ: %{http_code}\n' http://$MQ_PUB:15672/        # 200 = lista"
