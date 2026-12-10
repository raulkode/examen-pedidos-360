#!/bin/bash
# Espera a que los 3 brokers estén vivos y crea los topics (3 particiones, 3 réplicas, min.insync.replicas=2).
set -e
BS=kafka1:29092,kafka2:29092,kafka3:29092
cub kafka-ready -b "$BS" 3 180

crear() {   # crear <topic> <retención en ms>
  kafka-topics --bootstrap-server "$BS" --create --if-not-exists --topic "$1" \
    --partitions 3 --replication-factor 3 \
    --config min.insync.replicas=2 --config retention.ms="$2"
}

SIETE_DIAS=604800000
TREINTA_DIAS=2592000000
# Los 2 topics del flujo principal (eventos de negocio):
crear pedidos360.pedido-aceptado "$SIETE_DIAS"
crear pedidos360.stock-resultado "$SIETE_DIAS"
# Dead Letter Topics: aquí caen los mensajes que un consumidor no pudo procesar
crear pedidos360.pedido-aceptado.DLT "$TREINTA_DIAS"
crear pedidos360.stock-resultado.DLT "$TREINTA_DIAS"
# Salidas de Kafka Streams (ms-analytics)
crear pedidos360.pedidos-validos "$SIETE_DIAS"
crear pedidos360.pedidos-invalidos "$SIETE_DIAS"
crear pedidos360.kpi-producto "$SIETE_DIAS"

echo "=== Topics creados ==="
kafka-topics --bootstrap-server "$BS" --describe | grep -E "^Topic:|ReplicationFactor" || true
