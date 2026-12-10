package com.pedidos360.orders.messaging;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * Topología de RabbitMQ: 3 colas de trabajo (email, cocina, factura), cada una con su cola de cartas muertas (DLQ).
 * La declara el productor (y también ms-notify, con los mismos argumentos): declarar es idempotente.
 *
 *   cmd.direct (direct)   email.send -> q.cmd.email | kitchen.ticket -> q.cmd.kitchen | invoice.gen -> q.cmd.invoice
 *   cmd.topic  (topic)    email.* -> q.cmd.email   | kitchen.#       -> q.cmd.kitchen  | invoice.*   -> q.cmd.invoice
 *   cmd.dead.dlx (direct) email.send -> q.cmd.email.dlq | kitchen.ticket -> q.cmd.kitchen.dlq | invoice.gen -> q.cmd.invoice.dlq
 */
@Configuration
@ConditionalOnProperty(name = "pedidos360.rabbit.enabled", havingValue = "true")
public class RabbitTopology {

    public static final String CMD_DIRECT = "cmd.direct";
    public static final String CMD_TOPIC = "cmd.topic";
    public static final String CMD_DLX = "cmd.dead.dlx";

    public static final String Q_EMAIL = "q.cmd.email";
    public static final String Q_KITCHEN = "q.cmd.kitchen";
    public static final String Q_INVOICE = "q.cmd.invoice";

    public static final String RK_EMAIL = "email.send";
    public static final String RK_KITCHEN = "kitchen.ticket";
    public static final String RK_INVOICE = "invoice.gen";

    @Bean
    public Declarables topologiaComandos() {
        DirectExchange direct = new DirectExchange(CMD_DIRECT, true, false);
        TopicExchange topic = new TopicExchange(CMD_TOPIC, true, false);
        DirectExchange dlx = new DirectExchange(CMD_DLX, true, false);

        List<Declarable> todo = new ArrayList<>(List.of(direct, topic, dlx));
        cola(todo, Q_EMAIL, RK_EMAIL, "email.*", direct, topic, dlx);
        cola(todo, Q_KITCHEN, RK_KITCHEN, "kitchen.#", direct, topic, dlx);
        cola(todo, Q_INVOICE, RK_INVOICE, "invoice.*", direct, topic, dlx);
        return new Declarables(todo);
    }

    private static void cola(List<Declarable> todo, String nombre, String routingKey, String patron,
                             DirectExchange direct, TopicExchange topic, DirectExchange dlx) {
        Queue principal = QueueBuilder.durable(nombre)
                .withArgument("x-dead-letter-exchange", CMD_DLX)
                .withArgument("x-dead-letter-routing-key", routingKey)
                .build();
        Queue dlq = QueueBuilder.durable(nombre + ".dlq").build();
        Binding enDirect = BindingBuilder.bind(principal).to(direct).with(routingKey);
        Binding enTopic = BindingBuilder.bind(principal).to(topic).with(patron);
        Binding enDlx = BindingBuilder.bind(dlq).to(dlx).with(routingKey);
        todo.addAll(List.of(principal, dlq, enDirect, enTopic, enDlx));
    }
}
