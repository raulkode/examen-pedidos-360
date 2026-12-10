#!/bin/bash
# VERIFICACIÓN de punta a punta a través de API Gateway (sin token = 401, con token = datos).
source ~/p360/infra/aws/lib.sh
tok() { aws cognito-idp initiate-auth --auth-flow USER_PASSWORD_AUTH --client-id "$COGNITO_CLIENT_ID" \
  --auth-parameters "USERNAME=$1,PASSWORD=$TEST_PASSWORD" --query AuthenticationResult.IdToken --output text; }
ADMIN=$(tok admin); CLIENTE=$(tok cliente)
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
echo "1) catálogo SIN token           -> $(code $API_URL/api/catalog/products)   (esperado 401: lo rechaza API Gateway)"
echo "2) catálogo con token inválido  -> $(code -H 'Authorization: Bearer abc.def.ghi' $API_URL/api/catalog/products)   (esperado 401)"
echo "3) catálogo con token válido    -> $(code -H "Authorization: Bearer $ADMIN" $API_URL/api/catalog/products)   (esperado 200)"
echo "4) Kafka admin como CLIENTE     -> $(code -H "Authorization: Bearer $CLIENTE" $API_URL/api/kafka/topics)   (esperado 403: API Gateway lo deja pasar y el servicio exige ADMIN)"
echo "5) Kafka admin como ADMIN       -> $(code -H "Authorization: Bearer $ADMIN" $API_URL/api/kafka/topics)   (esperado 200)"
echo "6) RabbitMQ admin como ADMIN    -> $(code -H "Authorization: Bearer $ADMIN" $API_URL/api/rabbit/colas)   (esperado 200)"
echo
echo "--- Brokers del clúster Kafka"
curl -s -H "Authorization: Bearer $ADMIN" $API_URL/api/kafka/cluster | jq -c .
echo "--- Nodos del clúster RabbitMQ"
curl -s -H "Authorization: Bearer $ADMIN" $API_URL/api/rabbit/nodos | jq -c .
echo "--- Colas y DLQ"
curl -s -H "Authorization: Bearer $ADMIN" $API_URL/api/rabbit/colas | jq -r '.[] | "\(.nombre)  mensajes=\(.mensajes)"'
