#!/bin/bash
# Muestra qué servicios ya responden (cualquier código HTTP distinto de 000 significa que el puerto está vivo).
source ~/p360/infra/aws/lib.sh
chk() { printf '%-26s' "$1"; c=$(curl -s -m 5 -o /dev/null -w '%{http_code}' "$2" || true); echo "$c"; }
echo "--- ec2-kafka / ec2-mq"
chk "Kafka UI (8080)" "http://$KAFKA_PUB:8080/"
chk "RabbitMQ rabbit1 (15672)" "http://$MQ_PUB:15672/"
chk "RabbitMQ rabbit2 (15673)" "http://$MQ_PUB:15673/"
if [ -n "${APPS_IP:-}" ]; then
  echo "--- ec2-apps (401 = vivo y pidiendo token; 200 = health ok)"
  chk "orders  (8082)" "http://$APPS_IP:8082/actuator/health"
  chk "catalog (8081)" "http://$APPS_IP:8081/actuator/health"
  chk "notify  (8085)" "http://$APPS_IP:8085/actuator/health"
  chk "kafka-admin (8084)" "http://$APPS_IP:8084/api/kafka/topics"
  chk "rabbit-admin (8087)" "http://$APPS_IP:8087/api/rabbit/colas"
fi
