#!/bin/bash
# PASO 1: variables, security groups, Cognito (usuarios y grupos), RDS PostgreSQL y subida del código a S3.
set -euo pipefail
export AWS_DEFAULT_REGION=us-east-1
ENVF=~/p360.env
if [ ! -f "$ENVF" ]; then
  ACC=$(aws sts get-caller-identity --query Account --output text)
  cat > "$ENVF" <<EOT
export AWS_DEFAULT_REGION=us-east-1
export BUCKET=pedidos360-src-$ACC
export DB_USER=p360admin
export DB_PASSWORD='Pedidos360Db2026'
export RABBIT_PASSWORD='Rabbit360Pass'
export KAFKAUI_PASSWORD='KafkaUi360Pass'
export ERLANG_COOKIE='PEDIDOS360COOKIE'
export TEST_PASSWORD='Pedidos360!2026'
EOT
fi
save() { grep -v "^export $1=" "$ENVF" > "$ENVF.tmp" || true; echo "export $1='$2'" >> "$ENVF.tmp"; mv "$ENVF.tmp" "$ENVF"; }
source "$ENVF"

echo "== 1/5 Security groups"
VPC=$(aws ec2 describe-vpcs --filters Name=isDefault,Values=true --query 'Vpcs[0].VpcId' --output text)
mksg() {
  local id
  id=$(aws ec2 describe-security-groups --filters Name=group-name,Values="$1" Name=vpc-id,Values="$VPC" --query 'SecurityGroups[0].GroupId' --output text)
  if [ "$id" = "None" ]; then
    id=$(aws ec2 create-security-group --group-name "$1" --description "$1" --vpc-id "$VPC" --query GroupId --output text)
  fi
  echo "$id"
}
SG_APPS=$(mksg p360-apps); SG_KAFKA=$(mksg p360-kafka); SG_MQ=$(mksg p360-mq); SG_DB=$(mksg p360-db)
abrir()  { aws ec2 authorize-security-group-ingress --group-id "$1" --protocol tcp --port "$2" --cidr "$3" >/dev/null 2>&1 || true; }
desde()  { aws ec2 authorize-security-group-ingress --group-id "$1" --protocol tcp --port "$2" --source-group "$3" >/dev/null 2>&1 || true; }
for sg in $SG_APPS $SG_KAFKA $SG_MQ; do abrir $sg 22 0.0.0.0/0; done          # EC2 Instance Connect (consola)
abrir $SG_APPS 8081-8087 0.0.0.0/0     # API Gateway entra por aquí; cada servicio valida igual el JWT
abrir $SG_KAFKA 8080 0.0.0.0/0         # Kafka UI (pide usuario y clave)
desde $SG_KAFKA 9092-9094 $SG_APPS     # Kafka: solo las apps
abrir $SG_MQ 15672-15673 0.0.0.0/0     # consolas de RabbitMQ (piden usuario y clave)
desde $SG_MQ 5672-5673 $SG_APPS        # AMQP: solo las apps
desde $SG_DB 5432 $SG_APPS             # PostgreSQL: solo las apps
save SG_APPS $SG_APPS; save SG_KAFKA $SG_KAFKA; save SG_MQ $SG_MQ; save SG_DB $SG_DB

echo "== 2/5 Cognito"
source "$ENVF"
if [ -z "${COGNITO_USER_POOL_ID:-}" ]; then
  POOL=$(aws cognito-idp create-user-pool --pool-name pedidos360 \
    --policies 'PasswordPolicy={MinimumLength=8,RequireUppercase=false,RequireLowercase=false,RequireNumbers=false,RequireSymbols=false}' \
    --query UserPool.Id --output text)
  CLIENT=$(aws cognito-idp create-user-pool-client --user-pool-id "$POOL" --client-name pedidos360-web --no-generate-secret \
    --explicit-auth-flows ALLOW_USER_SRP_AUTH ALLOW_USER_PASSWORD_AUTH ALLOW_REFRESH_TOKEN_AUTH \
    --query UserPoolClient.ClientId --output text)
  for g in ADMIN OPERADOR CLIENTE; do aws cognito-idp create-group --user-pool-id "$POOL" --group-name $g >/dev/null; done
  mkuser() {  # mkuser <usuario> <nombre> <grupo>
    aws cognito-idp admin-create-user --user-pool-id "$POOL" --username "$1" --message-action SUPPRESS \
      --user-attributes Name=name,Value="$2" >/dev/null
    aws cognito-idp admin-set-user-password --user-pool-id "$POOL" --username "$1" --password "$TEST_PASSWORD" --permanent
    aws cognito-idp admin-add-user-to-group --user-pool-id "$POOL" --username "$1" --group-name "$3"
  }
  mkuser admin "Administrador" ADMIN
  mkuser operador "Operador" OPERADOR
  mkuser cliente "Cliente" CLIENTE
  save COGNITO_USER_POOL_ID "$POOL"; save COGNITO_CLIENT_ID "$CLIENT"
fi

echo "== 3/5 RDS PostgreSQL (tarda ~8 min en quedar disponible; sigue con el paso 2 mientras tanto)"
source "$ENVF"
if ! aws rds describe-db-instances --db-instance-identifier p360-db >/dev/null 2>&1; then
  aws rds create-db-instance --db-instance-identifier p360-db --engine postgres --db-instance-class db.t3.micro \
    --allocated-storage 20 --storage-type gp2 --master-username "$DB_USER" --master-user-password "$DB_PASSWORD" \
    --db-name orders --vpc-security-group-ids "$SG_DB" --no-publicly-accessible --no-multi-az \
    --backup-retention-period 0 >/dev/null
fi

echo "== 4/5 Código a S3"
aws s3 mb "s3://$BUCKET" 2>/dev/null || true
if [ ! -f ~/pedidos360-despliegue.zip ]; then echo "FALTA ~/pedidos360-despliegue.zip (súbelo con Actions > Upload file)"; exit 1; fi
aws s3 cp ~/pedidos360-despliegue.zip "s3://$BUCKET/despliegue.zip"
rm -f ~/pedidos360-despliegue.zip   # libera espacio en CloudShell (ya quedó en S3)

echo "== 5/5 Listo"
echo "User Pool: $COGNITO_USER_POOL_ID   Client: $COGNITO_CLIENT_ID"
echo "Usuarios de prueba: admin / operador / cliente (clave en TEST_PASSWORD de ~/p360.env)"
