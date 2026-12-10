package com.pedidos360.notify;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Consumidores de las 3 colas de trabajo. Si el método termina bien, Spring hace ACK; si lanza una excepción
 * (tras los reintentos configurados) hace NACK sin reencolar y RabbitMQ envía el mensaje a la DLQ de esa cola.
 */
@Component
public class ComandoListener {

    private final ProcesadorComandos procesador;

    public ComandoListener(ProcesadorComandos procesador) {
        this.procesador = procesador;
    }

    @RabbitListener(queues = RabbitTopology.Q_EMAIL)
    public void email(String cuerpo) {
        procesador.procesar(RabbitTopology.Q_EMAIL, cuerpo);
    }

    @RabbitListener(queues = RabbitTopology.Q_KITCHEN)
    public void cocina(String cuerpo) {
        procesador.procesar(RabbitTopology.Q_KITCHEN, cuerpo);
    }

    @RabbitListener(queues = RabbitTopology.Q_INVOICE)
    public void factura(String cuerpo) {
        procesador.procesar(RabbitTopology.Q_INVOICE, cuerpo);
    }
}
