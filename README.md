# Pedidos360 · EFT DSY1107

Plataforma de pedidos con microservicios Spring Boot (Java 21), RabbitMQ (comandos) y Kafka (eventos + Kafka Streams),
desplegada en AWS con Docker Compose. El frontend es React + Vite con Cognito (IDaaS).

```
frontend/          React + Vite (Amplify Hosting)
ms-orders/         pedidos y estados            :8082  /api/orders/*     PostgreSQL · produce eventos Kafka y comandos RabbitMQ
ms-catalog/        productos y stock            :8081  /api/catalog/*    PostgreSQL · consume/produce Kafka
ms-notify/         consumidor RabbitMQ          :8085  /api/notify/*     3 colas + 3 DLQ, reintentos y log de cartas muertas
ms-analytics/      Kafka Streams (sin puerto)   valida pedidos y calcula KPIs por ventana de tiempo
ms-kafka-admin/    administrador de Kafka       :8084  /api/kafka/*      cluster, topics (crear/modificar/eliminar), grupos y lag
ms-rabbit-admin/   administrador de RabbitMQ    :8087  /api/rabbit/*     nodos, colas, exchanges y bindings (crear/eliminar)
infra/kafka/       docker-compose: 3 ZooKeeper + 3 brokers + creación de topics
infra/kafka-ui/    docker-compose: Kafka UI
infra/mq/          docker-compose: clúster RabbitMQ de 2 nodos + topología (exchanges, 3 colas, 3 DLQ)
infra/apps/        docker-compose: los 6 microservicios
infra/aws/         scripts de CloudShell (pasos 1 a 5, verificación y demo)
```

## Arquitectura

```
Frontend (Amplify) --JWT--> API Gateway (JWT Authorizer = Cognito) --> ec2-apps:  orders, catalog, notify, kafka-admin, rabbit-admin, analytics
                                                                           |  eventos (Kafka)                 |  comandos (RabbitMQ)
                                                                       ec2-kafka: 3 ZK + 3 brokers + UI    ec2-mq: rabbit1 + rabbit2 (clúster)
Base de datos: RDS PostgreSQL (una base por servicio: orders y catalog)
```

* **Kafka = eventos** ("esto ocurrió"): `pedidos360.pedido-aceptado` (orders -> catalog) y `pedidos360.stock-resultado`
  (catalog -> orders), 3 particiones y 3 réplicas (`min.insync.replicas=2`, `acks=all`, clave = pedidoId). Un mensaje que falla
  va a `<topic>.DLT`. Kafka Streams (`ms-analytics`) calcula los KPIs.
* **RabbitMQ = comandos** ("haz esto"): `ms-orders` publica email, ticket de cocina y factura; `ms-notify` los procesa.
  Exchanges `cmd.direct` (clave exacta), `cmd.topic` (patrones) y `cmd.dead.dlx`. Colas `q.cmd.email|kitchen|invoice`,
  cada una con su DLQ (`.dlq`). Un mensaje que falla 3 veces va a la DLQ y se deja en el log.

## Pruebas

```bash
for s in ms-orders ms-catalog ms-notify ms-kafka-admin ms-rabbit-admin ms-analytics; do (cd $s && mvn test); done
```
No necesitan Docker: usan Kafka embebido o simulan RabbitMQ.

## Despliegue

Los pasos están en `infra/aws/` (`paso1.sh` ... `paso5.sh`, `verificar.sh`, `demo.sh`). Cada servicio valida el JWT de Cognito
por su cuenta, aunque API Gateway ya lo haya validado.
