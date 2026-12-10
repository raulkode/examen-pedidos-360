# ---- ec2-apps: los 6 microservicios ----
# 2 GB de swap por si la memoria se aprieta al arrancar las 6 JVM
dd if=/dev/zero of=/swapfile bs=1M count=2048 && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile
cd /opt/p360/infra/apps
cat > .env <<EOT
COGNITO_USER_POOL_ID=$COGNITO_USER_POOL_ID
KAFKA_HOST=$KAFKA_HOST
MQ_HOST=$MQ_HOST
RABBIT_PASSWORD=$RABBIT_PASSWORD
DB_HOST=$DB_HOST
DB_USER=$DB_USER
DB_PASSWORD=$DB_PASSWORD
EOT
# La base "orders" la crea RDS; la de catálogo se crea aquí (una base por servicio)
docker run --rm -e PGPASSWORD="$DB_PASSWORD" postgres:16-alpine psql -h "$DB_HOST" -U "$DB_USER" -d orders -c "CREATE DATABASE catalog" || true
docker compose up -d
echo "p360-listo-apps" >> /var/log/p360-init.log
