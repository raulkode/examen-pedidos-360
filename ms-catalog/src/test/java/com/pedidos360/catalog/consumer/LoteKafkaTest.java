package com.pedidos360.catalog.consumer;

import com.amazonaws.services.lambda.runtime.events.KafkaEvent;
import com.pedidos360.catalog.events.DeadLetterPublisher;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Lo que hacen las Lambdas consumidoras con cada lote. */
class LoteKafkaTest {

    private final DeadLetterPublisher deadLetter = mock(DeadLetterPublisher.class);

    private static KafkaEvent lote(String... cuerpos) {
        List<KafkaEvent.KafkaEventRecord> registros = Arrays.stream(cuerpos).map(cuerpo -> {
            KafkaEvent.KafkaEventRecord r = new KafkaEvent.KafkaEventRecord();
            r.setTopic("entrada");
            r.setKey(base64("1"));
            r.setValue(base64(cuerpo));
            return r;
        }).toList();
        KafkaEvent evento = new KafkaEvent();
        evento.setRecords(Map.of("entrada-0", registros));
        return evento;
    }

    private static String base64(String texto) {
        return Base64.getEncoder().encodeToString(texto.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void elMensajeInvalidoVaALaDltYElRestoSeProcesa() {
        List<String> procesados = new ArrayList<>();

        LoteKafka.procesar(lote("malo", "bueno"), cuerpo -> {
            if (cuerpo.equals("malo")) throw new IllegalArgumentException("inválido");
            procesados.add(cuerpo);
        }, deadLetter);

        assertThat(procesados).containsExactly("bueno");
        verify(deadLetter).enviar(eq("entrada"), eq("1"), eq("malo"), any());
    }

    @Test
    void unaFallaTecnicaSeRelanzaParaQueLambdaReintente() {
        assertThatThrownBy(() -> LoteKafka.procesar(lote("bueno"), cuerpo -> {
            throw new IllegalStateException("base de datos caída");
        }, deadLetter)).isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(deadLetter);
    }
}
