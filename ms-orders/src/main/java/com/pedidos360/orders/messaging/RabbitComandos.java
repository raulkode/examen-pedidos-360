package com.pedidos360.orders.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pedidos360.orders.model.EstadoPedido;
import com.pedidos360.orders.model.Pedido;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Publica los comandos en RabbitMQ DESPUÉS del commit (si el cambio de estado se revierte, no se manda nada).
 * Si RabbitMQ no responde se registra el error pero NO se rompe el pedido: la venta es más importante que el aviso.
 *
 * Enrutamiento:
 *   email    -> cmd.direct / email.send
 *   cocina   -> cmd.topic  / kitchen.ticket.thermal   (lo recoge el patrón kitchen.#)
 *   factura  -> cmd.direct / invoice.gen
 * Todos los mensajes llevan el mismo "envelope": type, eventId, timestamp, traceId, correlationId y data.
 */
@Component
@ConditionalOnProperty(name = "pedidos360.rabbit.enabled", havingValue = "true")
public class RabbitComandos implements ComandosPedido {

    private static final Logger log = LoggerFactory.getLogger(RabbitComandos.class);

    private final RabbitTemplate rabbit;
    private final ObjectMapper objectMapper;

    public RabbitComandos(RabbitTemplate rabbit, ObjectMapper objectMapper) {
        this.rabbit = rabbit;
        this.objectMapper = objectMapper;
    }

    @Override
    public void pedidoCreado(Pedido pedido) {
        despuesDelCommit(() -> enviar(RabbitTopology.CMD_DIRECT, RabbitTopology.RK_EMAIL, "EmailPedidoCreado", pedido));
    }

    @Override
    public void estadoCambiado(Pedido pedido) {
        despuesDelCommit(() -> {
            enviar(RabbitTopology.CMD_DIRECT, RabbitTopology.RK_EMAIL, "EmailEstadoPedido", pedido);
            if (pedido.getEstado() == EstadoPedido.ACEPTADO) {
                enviar(RabbitTopology.CMD_TOPIC, "kitchen.ticket.thermal", "TicketCocina", pedido);
                enviar(RabbitTopology.CMD_DIRECT, RabbitTopology.RK_INVOICE, "GenerarFactura", pedido);
            }
        });
    }

    private void despuesDelCommit(Runnable envio) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    envio.run();
                }
            });
        } else {
            envio.run();
        }
    }

    private void enviar(String exchange, String routingKey, String tipo, Pedido pedido) {
        try {
            String eventId = UUID.randomUUID().toString();
            Message mensaje = MessageBuilder.withBody(construirJson(tipo, eventId, pedido).getBytes(StandardCharsets.UTF_8))
                    .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                    .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                    .setMessageId(eventId)
                    .setHeader("type", tipo)
                    .build();
            rabbit.send(exchange, routingKey, mensaje);
            log.info("Comando {} enviado a RabbitMQ ({} / {}) pedido={}", tipo, exchange, routingKey, pedido.getId());
        } catch (Exception e) {
            log.error("No se pudo enviar el comando {} del pedido {} a RabbitMQ: {}", tipo, pedido.getId(), e.toString());
        }
    }

    String construirJson(String tipo, String eventId, Pedido pedido) throws JsonProcessingException {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("pedidoId", pedido.getId());
        data.put("cliente", pedido.getClienteUsername());
        data.put("estado", String.valueOf(pedido.getEstado()));
        data.put("total", pedido.getTotal());
        List<Map<String, Object>> items = new ArrayList<>();
        pedido.getItems().forEach(i -> items.add(Map.of(
                "producto", i.getProductoNombre(), "cantidad", i.getCantidad(), "precio", i.getPrecioUnitario())));
        data.put("items", items);

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("type", tipo);
        envelope.put("eventId", eventId);
        envelope.put("timestamp", Instant.now().toString());
        envelope.put("traceId", UUID.randomUUID().toString());
        envelope.put("correlationId", "pedido-" + pedido.getId());
        envelope.put("data", data);
        return objectMapper.writeValueAsString(envelope);
    }
}
