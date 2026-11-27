package com.pedidos360.analytics;

/** Indicador de un producto dentro de una ventana de tiempo. */
public record KpiProducto(Long productoId, String ventanaInicio, String ventanaFin, long pedidos, long unidades) {
}
