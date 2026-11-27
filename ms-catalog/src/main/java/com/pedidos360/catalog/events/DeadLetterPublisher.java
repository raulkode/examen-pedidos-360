package com.pedidos360.catalog.events;

/**
 * Salida de los mensajes que no se pueden procesar hacia su "dead letter topic": <topic>.DLT.
 * Así un mensaje malo no bloquea la partición y tampoco se pierde: queda para revisarlo.
 */
public interface DeadLetterPublisher {

    String SUFIJO = ".DLT";

    void enviar(String topicOrigen, String clave, String valor, Exception causa);
}
