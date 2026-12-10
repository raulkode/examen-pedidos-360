#!/bin/bash
# PASO 3: espera a RDS y crea ec2-apps (los 6 microservicios) con una IP elástica.
set -euo pipefail
source ~/p360/infra/aws/lib.sh
echo "Esperando a que RDS esté disponible (puede tardar unos minutos)..."
aws rds wait db-instance-available --db-instance-identifier p360-db
save DB_HOST "$(aws rds describe-db-instances --db-instance-identifier p360-db --query 'DBInstances[0].Endpoint.Address' --output text)"
if [ -z "${APPS_ID:-}" ]; then save APPS_ID "$(lanzar ec2-apps t3.large "$SG_APPS" apps)"; fi
aws ec2 wait instance-running --instance-ids "$APPS_ID"
if [ -z "${APPS_IP:-}" ]; then
  ALLOC=$(aws ec2 allocate-address --domain vpc --query AllocationId --output text)
  aws ec2 associate-address --instance-id "$APPS_ID" --allocation-id "$ALLOC" >/dev/null
  save APPS_ALLOC "$ALLOC"; save APPS_IP "$(aws ec2 describe-addresses --allocation-ids "$ALLOC" --query 'Addresses[0].PublicIp' --output text)"
fi
echo "ec2-apps: IP pública fija $APPS_IP"
echo "Los microservicios arrancan en ~4-6 min. Revisa con:  bash ~/p360/infra/aws/estado.sh"
