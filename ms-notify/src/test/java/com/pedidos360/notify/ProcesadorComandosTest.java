package com.pedidos360.notify;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProcesadorComandosTest {

    private Estadisticas estadisticas;
    private ProcesadorComandos procesador;

    @BeforeEach
    void preparar() {
        estadisticas = new Estadisticas();
        procesador = new ProcesadorComandos(new ObjectMapper(), estadisticas);
    }

    private static String comando(String eventId, boolean fallar) {
        return "{\"type\":\"EmailEstadoPedido\",\"eventId\":\"" + eventId + "\",\"timestamp\":\"2026-12-01T10:00:00Z\","
                + "\"traceId\":\"t1\",\"correlationId\":\"pedido-7\",\"data\":{\"pedidoId\":7,\"cliente\":\"ana\","
                + "\"estado\":\"ACEPTADO\",\"total\":2500,\"items\":[{\"producto\":\"Pan\",\"cantidad\":2}],\"simularError\":" + fallar + "}}";
    }

    @Test
    void procesaUnComandoValido() {
        procesador.procesar(RabbitTopology.Q_EMAIL, comando("e1", false));
        assertThat(estadisticas.procesados().get(RabbitTopology.Q_EMAIL).get()).isEqualTo(1);
    }

    @Test
    void esIdempotenteConElMismoEventId() {
        procesador.procesar(RabbitTopology.Q_EMAIL, comando("e2", false));
        procesador.procesar(RabbitTopology.Q_EMAIL, comando("e2", false));
        assertThat(estadisticas.procesados().get(RabbitTopology.Q_EMAIL).get()).isEqualTo(1);
        assertThat(estadisticas.duplicados().get(RabbitTopology.Q_EMAIL).get()).isEqualTo(1);
    }

    @Test
    void unaFallaSimuladaLanzaExcepcionParaQueSeReintenteYTermineEnLaDlq() {
        assertThatThrownBy(() -> procesador.procesar(RabbitTopology.Q_KITCHEN, comando("e3", true)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void unMensajeIlegibleOSinEventIdSeRechazaSinReintentar() {
        assertThatThrownBy(() -> procesador.procesar(RabbitTopology.Q_INVOICE, "esto no es json"))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> procesador.procesar(RabbitTopology.Q_INVOICE, "{\"data\":{}}"))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    }
}
