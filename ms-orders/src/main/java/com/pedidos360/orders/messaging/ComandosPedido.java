package com.pedidos360.orders.messaging;

import com.pedidos360.orders.model.Pedido;

/**
 * Comandos asíncronos que ms-orders le encarga a ms-notify por RabbitMQ (email, ticket de cocina, factura).
 * RabbitMQ = comandos ("haz esto"); Kafka = eventos ("esto ocurrió").
 */
public interface ComandosPedido {

    void pedidoCreado(Pedido pedido);

    void estadoCambiado(Pedido pedido);
}
