#!/bin/bash
# PASO 5: compila el frontend (React) con los datos de Cognito y del API Gateway, y lo publica en AWS Amplify.
set -euo pipefail
source ~/p360/infra/aws/lib.sh
export PATH=~/node-v20.18.1-linux-x64/bin:$PATH
if ! command -v node >/dev/null || [ "$(node -p 'process.versions.node.split(".")[0]')" -lt 18 ]; then
  echo "Descargando Node 20..."
  curl -fsSL https://nodejs.org/dist/v20.18.1/node-v20.18.1-linux-x64.tar.xz | tar -xJ -C ~
fi
cd ~/p360/frontend
cat > .env <<EOT
VITE_API_BASE_URL=$API_URL/api
VITE_COGNITO_USER_POOL_ID=$COGNITO_USER_POOL_ID
VITE_COGNITO_CLIENT_ID=$COGNITO_CLIENT_ID
VITE_AWS_REGION=us-east-1
EOT
npm install --no-audit --no-fund
npm run build
rm -f ~/dist.zip && (cd dist && zip -qr ~/dist.zip .)

if [ -z "${AMPLIFY_APP:-}" ]; then
  save AMPLIFY_APP "$(aws amplify create-app --name pedidos360 --query app.appId --output text)"
  aws amplify create-branch --app-id "$AMPLIFY_APP" --branch-name main >/dev/null
  # las rutas de React Router (/orders, /catalog...) deben devolver index.html
  aws amplify update-app --app-id "$AMPLIFY_APP" --custom-rules \
    '[{"source":"</^[^.]+$|\\.(?!(css|gif|ico|jpg|js|png|txt|svg|woff|woff2|ttf|map|json)$)([^.]+$)/>","target":"/index.html","status":"200"}]' >/dev/null
fi
DEP=$(aws amplify create-deployment --app-id "$AMPLIFY_APP" --branch-name main)
URL=$(echo "$DEP" | jq -r .zipUploadUrl); JOB=$(echo "$DEP" | jq -r .jobId)
curl -s -T ~/dist.zip "$URL" >/dev/null
aws amplify start-deployment --app-id "$AMPLIFY_APP" --branch-name main --job-id "$JOB" >/dev/null
echo "Frontend publicado: https://main.$AMPLIFY_APP.amplifyapp.com   (tarda ~1 min en estar visible)"
