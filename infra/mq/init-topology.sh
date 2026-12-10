#!/bin/sh
# Crea la topología por la API HTTP de RabbitMQ. Los argumentos de las colas son idénticos a los que declara
# Spring AMQP (ms-orders y ms-notify), así que declarar dos veces no genera conflicto.
U="pedidos360:${RABBITMQ_PASSWORD}"
API="http://rabbit1:15672/api"
H="content-type: application/json"

until curl -sf -u "$U" "$API/overview" >/dev/null; do echo "esperando a rabbit1..."; sleep 3; done
until [ "$(curl -s -u "$U" "$API/nodes" | grep -o '"running":true' | wc -l)" -ge 2 ]; do echo "esperando el 2.º nodo del clúster..."; sleep 3; done
echo "Clúster con 2 nodos activos"

put()  { curl -sf -u "$U" -H "$H" -X PUT  "$API/$1" -d "$2" >/dev/null && echo "ok  $1" || echo "FALLO $1"; }
post() { curl -sf -u "$U" -H "$H" -X POST "$API/$1" -d "$2" >/dev/null && echo "ok  $1" || echo "FALLO $1"; }

# Las colas q.cmd.* se replican en los 2 nodos
put "policies/%2F/ha-colas" '{"pattern":"^q\\.cmd\\.","definition":{"ha-mode":"all","ha-sync-mode":"automatic"},"apply-to":"queues"}'

# Exchanges: direct (clave exacta), topic (patrones) y el de cartas muertas
put "exchanges/%2F/cmd.direct"   '{"type":"direct","durable":true}'
put "exchanges/%2F/cmd.topic"    '{"type":"topic","durable":true}'
put "exchanges/%2F/cmd.dead.dlx" '{"type":"direct","durable":true}'

cola() {   # cola <nombre> <routing key principal> <patrón topic>
  put "queues/%2F/$1.dlq" '{"durable":true,"arguments":{}}'
  put "queues/%2F/$1" "{\"durable\":true,\"arguments\":{\"x-dead-letter-exchange\":\"cmd.dead.dlx\",\"x-dead-letter-routing-key\":\"$2\"}}"
  post "bindings/%2F/e/cmd.direct/q/$1"   "{\"routing_key\":\"$2\"}"
  post "bindings/%2F/e/cmd.topic/q/$1"    "{\"routing_key\":\"$3\"}"
  post "bindings/%2F/e/cmd.dead.dlx/q/$1.dlq" "{\"routing_key\":\"$2\"}"
}
cola q.cmd.email   email.send     'email.*'
cola q.cmd.kitchen kitchen.ticket 'kitchen.#'
cola q.cmd.invoice invoice.gen    'invoice.*'

echo "=== Topología lista ==="
