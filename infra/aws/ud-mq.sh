# ---- ec2-mq: clúster RabbitMQ de 2 nodos ----
cd /opt/p360/infra/mq
printf 'RABBIT_PASSWORD=%s\nERLANG_COOKIE=%s\n' "$RABBIT_PASSWORD" "$ERLANG_COOKIE" > .env
docker compose up -d
echo "p360-listo-mq" >> /var/log/p360-init.log
