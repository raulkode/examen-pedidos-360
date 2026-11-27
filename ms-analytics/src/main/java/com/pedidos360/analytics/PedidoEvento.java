package com.pedidos360.analytics;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/** Copia local del contrato PedidoAceptado que publica ms-orders. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PedidoEvento(String eventId, Long pedidoId, List<Item> items) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Item(Long productoId, Integer cantidad) {
    }

    /** @return el motivo del rechazo, o null si el evento es válido. */
    public String motivoInvalido() {
        if (eventId == null || eventId.isBlank()) return "falta eventId";
        if (pedidoId == null) return "falta pedidoId";
        if (items == null || items.isEmpty()) return "el pedido no tiene items";
        for (Item item : items) {
            if (item == null || item.productoId() == null) return "hay un item sin productoId";
            if (item.cantidad() == null || item.cantidad() <= 0) return "la cantidad debe ser mayor que 0";
        }
        return null;
    }
}
