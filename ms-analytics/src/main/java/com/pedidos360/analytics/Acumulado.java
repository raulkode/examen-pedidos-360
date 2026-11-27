package com.pedidos360.analytics;

/** Estado que Kafka Streams guarda por producto y ventana. "pedidos" cuenta las líneas de pedido de ese producto. */
public record Acumulado(long pedidos, long unidades) {

    public static Acumulado cero() {
        return new Acumulado(0, 0);
    }

    public Acumulado sumar(int cantidad) {
        return new Acumulado(pedidos + 1, unidades + cantidad);
    }
}
