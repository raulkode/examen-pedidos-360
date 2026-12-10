#!/bin/bash
# PASO 4: API Gateway (HTTP API) con JWT Authorizer de Cognito y las rutas hacia los microservicios.
set -euo pipefail
source ~/p360/infra/aws/lib.sh
if [ -z "${API_ID:-}" ]; then
  save API_ID "$(aws apigatewayv2 create-api --name pedidos360-api --protocol-type HTTP \
    --cors-configuration '{"AllowOrigins":["*"],"AllowMethods":["GET","POST","PUT","PATCH","DELETE","OPTIONS"],"AllowHeaders":["authorization","content-type"],"MaxAge":3600}' \
    --query ApiId --output text)"
  AUTH=$(aws apigatewayv2 create-authorizer --api-id "$API_ID" --name cognito-jwt --authorizer-type JWT \
    --identity-source '$request.header.Authorization' \
    --jwt-configuration "Audience=$COGNITO_CLIENT_ID,Issuer=https://cognito-idp.us-east-1.amazonaws.com/$COGNITO_USER_POOL_ID" \
    --query AuthorizerId --output text)
  for r in orders:8082 catalog:8081 notify:8085 kafka:8084 rabbit:8087; do
    n=${r%%:*}; p=${r##*:}
    I1=$(aws apigatewayv2 create-integration --api-id "$API_ID" --integration-type HTTP_PROXY --integration-method ANY \
      --integration-uri "http://$APPS_IP:$p/api/$n/{proxy}" --payload-format-version 1.0 --query IntegrationId --output text)
    I2=$(aws apigatewayv2 create-integration --api-id "$API_ID" --integration-type HTTP_PROXY --integration-method ANY \
      --integration-uri "http://$APPS_IP:$p/api/$n" --payload-format-version 1.0 --query IntegrationId --output text)
    aws apigatewayv2 create-route --api-id "$API_ID" --route-key "ANY /api/$n/{proxy+}" --target "integrations/$I1" \
      --authorization-type JWT --authorizer-id "$AUTH" >/dev/null
    aws apigatewayv2 create-route --api-id "$API_ID" --route-key "ANY /api/$n" --target "integrations/$I2" \
      --authorization-type JWT --authorizer-id "$AUTH" >/dev/null
    [ "$n" = orders ] && { O1=$I1; O2=$I2; }
    echo "ruta /api/$n -> $APPS_IP:$p"
  done
  # Preflight de CORS: las rutas OPTIONS no llevan token. Apuntan al servicio de pedidos, que responde 200 a cualquier OPTIONS.
  # (la integración con {proxy} solo se puede unir a rutas con {proxy+}; la exacta, a las rutas exactas)
  for n in orders catalog notify kafka rabbit; do
    aws apigatewayv2 create-route --api-id "$API_ID" --route-key "OPTIONS /api/$n/{proxy+}" --target "integrations/$O1" --authorization-type NONE >/dev/null
    aws apigatewayv2 create-route --api-id "$API_ID" --route-key "OPTIONS /api/$n" --target "integrations/$O2" --authorization-type NONE >/dev/null
  done
  aws apigatewayv2 create-stage --api-id "$API_ID" --stage-name '$default' --auto-deploy >/dev/null
fi
save API_URL "https://$API_ID.execute-api.us-east-1.amazonaws.com"
echo "API Gateway: $API_URL"
