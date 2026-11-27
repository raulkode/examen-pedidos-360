# Pedidos360 (microservicios con eventos)

```
pedidos360/
├── frontend/      React + Vite (sin cambios)
├── docker-compose.yml   Kafka (solo desarrollo local)
├── ms-catalog/    Spring Boot · productos y stock · /api/catalog/* · puerto 8081
└── ms-orders/     Spring Boot · pedidos y estados · /api/orders/*  · puerto 8082
```

## Cómo se comunican los servicios

| Qué | Cómo | Dónde |
|---|---|---|
| Consultar un producto (precio, stock) al crear un pedido | HTTP síncrono con el JWT del usuario | `CatalogClient` (ms-orders) -> API Gateway -> ms-catalog |
| Descontar stock al ACEPTAR un pedido | **Evento** (asíncrono) | **Kafka** (en AWS un broker en una EC2 propia; en local un Kafka en Docker) |

**Kafka es el único bus.** Los microservicios publican directamente en el broker (con confirmación `acks=all`) y las
Lambdas consumidoras se disparan desde el topic (event source mapping de tipo Apache Kafka). El broker corre en una EC2
dentro de la VPC (el laboratorio no permite crear Amazon MSK). Va **sin cifrado ni autenticación**, protegido solo por
security groups: válido para un laboratorio, no para producción.

### Flujo de "aceptar pedido"

```
Operador acepta el pedido (PATCH /api/orders/{id}/estado)
  1. ms-orders (Lambda API): estado=ACEPTADO + fila en outbox_eventos (misma transacción)
  2. tras el commit publica PedidoAceptado en el topic pedidos360.pedido-aceptado (clave = pedidoId)
  3. Kafka dispara la Lambda ms-catalog-stock-consumer con el lote de mensajes
  4. ms-catalog-stock-consumer: descuenta stock (idempotente, atómico)
  5. publica StockDescontado / StockRechazado en el topic pedidos360.stock-resultado
  6. Kafka dispara la Lambda ms-orders-stock-result-consumer
  7. ms-orders-stock-result-consumer: confirma el stock del pedido
     o, si fue rechazado, lo cancela (compensación) con el motivo
```

Reglas que hacen seguro el flujo:

* **Outbox** (ms-orders): el evento se guarda junto con el cambio de estado; solo se marca como publicado cuando
  Kafka **confirma** la recepción (`acks=all`). Si falla queda pendiente y se reintenta en la siguiente
  aceptación o con `POST /api/orders/outbox/reintentar` (solo Admin).
* **Reconciliación**: `POST /api/orders/stock/reconciliar` (solo Admin) vuelve a emitir el evento de los pedidos
  aceptados sin stock confirmado. El eventId es fijo (`pedido-<id>`), así que no descuenta dos veces.
* **Idempotencia** (ms-catalog): tabla `eventos_procesados`. Kafka entrega "al menos una vez" y Lambda reintenta lotes
  completos; un evento repetido no vuelve a descontar stock (solo reenvía el resultado guardado).
* **Descuento atómico**: una sola sentencia SQL condicionada al stock, sin pisarse con otros consumidores.
* **Stock reservado**: al crear pedidos se resta lo de pedidos CREADO y de los ACEPTADO sin confirmación
  (`stockConfirmado = false`), para que no haya una ventana en la que ese stock parezca libre.
* **Base de datos por servicio**: cada microservicio tiene su propia instancia RDS.
* **Orden**: la clave del mensaje es el `pedidoId`, así que los eventos de un pedido van a la misma partición y se procesan en orden.
* **Mensajes envenenados**: un mensaje ilegible o inválido (JSON roto, faltan campos) se registra y se **descarta** en el
  handler, porque reintentarlo no lo arregla y bloquearía la partición. Una falla técnica (RDS caída, Kafka no confirma)
  lanza la excepción y Lambda reintenta el lote (configura reintentos máximos y un destino de fallos en el event source mapping).

### Topics de Kafka

| Topic | Publica | Consume | Evento |
|---|---|---|---|
| `pedidos360.pedido-aceptado` | ms-orders (Lambda API) | `ms-catalog-stock-consumer` | `PedidoAceptado` |
| `pedidos360.stock-resultado` | ms-catalog (Lambda consumidora) | `ms-orders-stock-result-consumer` | `StockDescontado` / `StockRechazado` |

Crea los topics antes de usar la app (ver la guía, sección 8). El mensaje lleva el header `tipo` con el tipo de evento.

### Contrato de eventos (JSON)

`PedidoAceptado` (ms-orders -> ms-catalog):
```json
{ "eventId": "uuid", "tipo": "PedidoAceptado", "version": 1, "ocurridoEn": "2026-11-01T15:00:00Z",
  "pedidoId": 12, "items": [ { "productoId": 1, "cantidad": 2 } ] }
```
`StockDescontado` / `StockRechazado` (ms-catalog -> ms-orders):
```json
{ "eventId": "res-<eventId origen>", "tipo": "StockRechazado", "version": 1, "ocurridoEn": "2026-11-01T15:00:01Z",
  "eventoOrigenId": "uuid", "pedidoId": 12, "motivo": "Stock insuficiente para 'Mouse': disponible 1, solicitado 2" }
```
El contrato JSON **no cambió**; solo cambió el transporte.

## Compilar (cada servicio por separado)

```bash
cd ms-catalog && mvn clean package     # -> target/ms-pedidos360-catalog-1.0.0-aws.jar
cd ms-orders  && mvn clean package     # -> target/ms-pedidos360-orders-1.0.0-aws.jar
```
El jar `-aws.jar` es el que se sube a Lambda (pesa ~90 MB por el cliente de Kafka y el SDK de AWS: **súbelo por S3**, no
directo a la consola, que admite 50 MB). **Cada jar se usa en dos Lambdas** (API y consumidora), cambiando solo el handler.

## Ejecutar en local (perfil `local`, base H2 en memoria)

```bash
cd ms-catalog && mvn spring-boot:run     # :8081
cd ms-orders  && mvn spring-boot:run     # :8082  (usa CATALOG_SERVICE_URL=http://localhost:8081 por defecto)
```
Los endpoints exigen un JWT de Cognito (`Authorization: Bearer <idToken>`).

Por defecto no hace falta ningún broker: los eventos solo se escriben en el log, así que **el stock no se descuenta**
al aceptar. Para probar el flujo completo **sin AWS** se levanta un Kafka en Docker y se activan estas variables en
**ambos** servicios:

```bash
docker compose up -d                     # Kafka en localhost:9092 (sin autenticación)
export KAFKA_ENABLED=true KAFKA_LOCAL_CONSUMER=true
```
Con `KAFKA_LOCAL_CONSUMER=true` cada servicio escucha su topic y hace lo que en AWS hacen las Lambdas consumidoras.

## Las 4 Lambdas

| Lambda | Jar | Handler | Disparador |
|---|---|---|---|
| `ms-catalog-api` | catalog | `com.pedidos360.catalog.aws.StreamLambdaHandler::handleRequest` | API Gateway |
| `ms-orders-api` | orders | `com.pedidos360.orders.aws.StreamLambdaHandler::handleRequest` | API Gateway |
| `ms-catalog-stock-consumer` | catalog | `com.pedidos360.catalog.aws.StockConsumerHandler::handleRequest` | Apache Kafka, topic `pedidos360.pedido-aceptado` |
| `ms-orders-stock-result-consumer` | orders | `com.pedidos360.orders.aws.StockResultHandler::handleRequest` | Apache Kafka, topic `pedidos360.stock-resultado` |

Las Lambdas siguen dentro de la VPC y alcanzan el broker por su **IP privada, puerto 9092**. El security group del broker
permite 9092 solo desde `sgpedidos360-lambda` y desde sí mismo (para el disparador). Si más adelante hay Amazon MSK
disponible: `SPRING_PROFILES_ACTIVE=aws,msk` y los bootstrap servers del puerto 9098.

## Variables de entorno

| Variable | Valor | Lambdas |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `aws` | las 4 |
| `DB_PROXY_ENDPOINT` / `DB_NAME` / `DB_USERNAME` / `DB_PASSWORD` | los de **la RDS de ese servicio** (catalog o orders) | las 4 |
| `COGNITO_USER_POOL_ID` | el User Pool ID de Cognito | las 4 |
| `ALLOWED_ORIGIN` | dominio de Amplify | las 2 API |
| `CATALOG_SERVICE_URL` | invoke URL del API Gateway (sin `/api`) | solo `ms-orders-api` |
| `KAFKA_BOOTSTRAP_SERVERS` | IP privada de la EC2 con Kafka (`172.31.x.x:9092`) | `ms-orders-api`, `ms-catalog-stock-consumer` |
| `KAFKA_ENABLED` | opcional; en `aws` por defecto `true` | las que usan `KAFKA_BOOTSTRAP_SERVERS` |
| `KAFKA_PEDIDO_ACEPTADO_TOPIC` / `KAFKA_STOCK_RESULTADO_TOPIC` | opcionales; por defecto `pedidos360.pedido-aceptado` / `pedidos360.stock-resultado` | las que usan `KAFKA_BOOTSTRAP_SERVERS` |

`ms-orders-stock-result-consumer` no publica eventos, así que no necesita `KAFKA_BOOTSTRAP_SERVERS`
(el event source mapping usa su propia configuración). Ya **no existen** las variables `RABBITMQ_*` ni los ARN de SNS.

## Kafka Streams, administrador y clúster

| Módulo | Qué hace |
|---|---|
| `ms-analytics/` | Kafka Streams: valida cada `PedidoAceptado` y calcula pedidos y unidades por producto en ventanas de 1 minuto (+15 s de gracia). Proceso siempre encendido (no va en Lambda). |
| `ms-kafka-admin/` | API REST (puerto 8084, JWT de Cognito, solo ADMIN) para topics y consumer groups. |
| `docker-compose-cluster.yml` | 3 brokers KRaft: topics con 3 particiones y 3 réplicas. |

Topics nuevos: `pedidos360.pedidos-validos`, `pedidos360.pedidos-invalidos`, `pedidos360.kpi-producto`
(clave `productoId@inicioVentana`), `pedidos360.pedido-aceptado.DLT` y `pedidos360.stock-resultado.DLT`.

**DLT:** un mensaje ilegible o inválido que llega a un consumidor va a `<topic>.DLT`. En los `@KafkaListener` locales,
además, una falla técnica se reintenta 2 veces y luego va a la DLT; en las Lambdas la falla técnica la reintenta
Lambda. `ms-orders-stock-result-consumer` ahora también necesita `KAFKA_BOOTSTRAP_SERVERS`.

### API del administrador (`/api/kafka`)

| Método y ruta | Acción |
|---|---|
| `GET /topics`, `GET /topics/{nombre}` | listar y describir (particiones, réplicas, líder, ISR, configuración) |
| `POST /topics` | crear: `{"nombre":"x","particiones":3,"replicas":3,"config":{"retention.ms":"86400000"}}` |
| `PATCH /topics/{nombre}/config` | cambiar configuración: `{"config":{"cleanup.policy":"compact"}}` |
| `PUT /topics/{nombre}/particiones` | aumentar particiones: `{"total":6}` |
| `DELETE /topics/{nombre}` | eliminar |
| `GET /grupos`, `GET /grupos/{id}`, `DELETE /grupos/{id}` | consumer groups, offsets y lag |

### Pruebas

```bash
cd ms-analytics   && mvn test   # topología (TopologyTestDriver) y app completa sobre 3 brokers embebidos
cd ms-kafka-admin && mvn test   # seguridad, topics 3x3 y lag
cd ms-catalog     && mvn test   # idempotencia, lote de Lambda y DLT
cd ms-orders      && mvn test   # compensación, lote de Lambda y DLT
```
No necesitan Docker.

### Limitaciones conocidas

* Los 3 brokers corren en una sola máquina: hay réplicas, pero no tolera la caída de la máquina.
* El KPI no deduplica: si un evento se reenvía (reconciliación), se cuenta otra vez.
* Kafka va sin cifrado ni autenticación (solo laboratorio).
