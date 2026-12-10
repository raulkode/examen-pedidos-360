#!/bin/bash
# DEMO del flujo completo: crea un pedido, lo acepta (Kafka descuenta stock; RabbitMQ manda email, cocina y factura)
# y provoca un mensaje fallido que termina en la DLQ.
source ~/p360/infra/aws/lib.sh
tok() { aws cognito-idp initiate-auth --auth-flow USER_PASSWORD_AUTH --client-id "$COGNITO_CLIENT_ID" \
  --auth-parameters "USERNAME=$1,PASSWORD=$TEST_PASSWORD" --query AuthenticationResult.IdToken --output text; }
ADMIN=$(tok admin); CLIENTE=$(tok cliente)
H() { echo "Authorization: Bearer $1"; }
J="content-type: application/json"
PID=$(curl -s -H "$(H $ADMIN)" $API_URL/api/catalog/products | jq '.[0].id')
echo "Producto usado: $PID  (stock antes: $(curl -s -H "$(H $ADMIN)" $API_URL/api/catalog/products/$PID | jq .stock))"
PED=$(curl -s -H "$(H $CLIENTE)" -H "$J" -X POST $API_URL/api/orders -d "{\"items\":[{\"productoId\":$PID,\"cantidad\":1}]}" | jq .id)
echo "Pedido creado por el cliente: $PED"
for e in ACEPTADO EN_PREPARACION; do
  curl -s -o /dev/null -w "  -> $e: %{http_code}\n" -H "$(H $ADMIN)" -H "$J" -X PATCH $API_URL/api/orders/$PED/estado -d "{\"estado\":\"$e\"}"
done
sleep 5
echo "Stock después (Kafka lo descontó): $(curl -s -H "$(H $ADMIN)" $API_URL/api/catalog/products/$PID | jq .stock)"
echo "Estado del pedido: $(curl -s -H "$(H $ADMIN)" $API_URL/api/orders/$PED | jq -r .estado)  stockConfirmado=$(curl -s -H "$(H $ADMIN)" $API_URL/api/orders/$PED | jq .stockConfirmado)"
echo
echo "--- Un mensaje que FALLA a propósito en la cola de cocina (3 intentos y luego a la DLQ)"
curl -s -H "$(H $ADMIN)" -H "$J" -X POST $API_URL/api/notify/prueba -d '{"cola":"kitchen","fallar":true}' | jq -c .
sleep 12
curl -s -H "$(H $ADMIN)" -X POST $API_URL/api/notify/dlq/revisar | jq -c .
curl -s -H "$(H $ADMIN)" $API_URL/api/notify/estado | jq .
