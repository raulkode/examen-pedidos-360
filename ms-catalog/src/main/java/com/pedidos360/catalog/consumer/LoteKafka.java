package com.pedidos360.catalog.consumer;

import com.amazonaws.services.lambda.runtime.events.KafkaEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.pedidos360.catalog.events.DeadLetterPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Recorre el lote que Kafka entrega a la Lambda.
 *  - mensaje ilegible o inválido: va a la DLT y se sigue con el resto;
 *  - falla técnica (RDS caída, Kafka no confirma): la excepción sube y Lambda reintenta el lote.
 */
public final class LoteKafka {

    private static final Logger log = LoggerFactory.getLogger(LoteKafka.class);

    @FunctionalInterface
    public interface Procesador {
        void procesar(String cuerpo) throws JsonProcessingException;
    }

    private LoteKafka() {
    }

    public static int procesar(KafkaEvent event, Procesador procesador, DeadLetterPublisher deadLetter) {
        int total = 0;
        for (Map.Entry<String, List<KafkaEvent.KafkaEventRecord>> particion : event.getRecords().entrySet()) {
            for (KafkaEvent.KafkaEventRecord registro : particion.getValue()) {
                total++;
                if (registro.getValue() == null) {
                    log.warn("Mensaje sin cuerpo en {} (offset {}); se ignora", particion.getKey(), registro.getOffset());
                    continue;
                }
                // El cuerpo llega en Base64.
                String cuerpo = decodificar(registro.getValue());
                log.info("Procesando mensaje {} (offset {}): {}", particion.getKey(), registro.getOffset(), cuerpo);
                try {
                    procesador.procesar(cuerpo);
                } catch (JsonProcessingException | IllegalArgumentException ex) {
                    log.error("Mensaje inválido en {} (offset {}): {}",
                            particion.getKey(), registro.getOffset(), ex.getMessage());
                    deadLetter.enviar(registro.getTopic(), decodificar(registro.getKey()), cuerpo, ex);
                }
            }
        }
        return total;
    }

    private static String decodificar(String base64) {
        return base64 == null ? null : new String(Base64.getDecoder().decode(base64), StandardCharsets.UTF_8);
    }
}
