package com.pedidos360.orders.messaging;

import com.pedidos360.orders.model.Pedido;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Sin RabbitMQ (pedidos360.rabbit.enabled=false): solo deja un log. */
@Component
@ConditionalOnProperty(name = "pedidos360.rabbit.enabled", havingValue = "false", matchIfMissing = true)
public class LogComandos implements ComandosPedido {

    private static final Logger log = LoggerFactory.getLogger(LogComandos.class);

    @Override
    public void pedidoCreado(Pedido pedido) {
        log.info("[sin RabbitMQ] pedido {} creado: no se envían comandos", pedido.getId());
    }

    @Override
    public void estadoCambiado(Pedido pedido) {
        log.info("[sin RabbitMQ] pedido {} pasó a {}: no se envían comandos", pedido.getId(), pedido.getEstado());
    }
}
