# ---- ec2-kafka: 3 ZooKeeper + 3 brokers + topics, y Kafka UI ----
cd /opt/p360/infra/kafka
echo "KAFKA_HOST=$IP_PRIVADA" > .env
docker compose up -d
cd /opt/p360/infra/kafka-ui
echo "KAFKAUI_PASSWORD=$KAFKAUI_PASSWORD" > .env
docker compose up -d
echo "p360-listo-kafka" >> /var/log/p360-init.log
