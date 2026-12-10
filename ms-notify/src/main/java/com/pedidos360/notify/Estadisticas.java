package com.pedidos360.notify;

import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Contadores en memoria para mostrar en la demo qué procesó cada cola y qué cayó en las DLQ. */
@Component
public class Estadisticas {

    private static final int MAX_REGISTROS = 50;

    private final Map<String, AtomicLong> procesados = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> duplicados = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> cartasMuertas = new ConcurrentHashMap<>();
    private final Deque<String> ultimasCartasMuertas = new ArrayDeque<>();

    public void procesado(String cola) {
        procesados.computeIfAbsent(cola, k -> new AtomicLong()).incrementAndGet();
    }

    public void duplicado(String cola) {
        duplicados.computeIfAbsent(cola, k -> new AtomicLong()).incrementAndGet();
    }

    public synchronized void cartaMuerta(String dlq, String resumen) {
        cartasMuertas.computeIfAbsent(dlq, k -> new AtomicLong()).incrementAndGet();
        ultimasCartasMuertas.addFirst(resumen);
        while (ultimasCartasMuertas.size() > MAX_REGISTROS) {
            ultimasCartasMuertas.removeLast();
        }
    }

    public Map<String, AtomicLong> procesados() {
        return procesados;
    }

    public Map<String, AtomicLong> duplicados() {
        return duplicados;
    }

    public Map<String, AtomicLong> cartasMuertas() {
        return cartasMuertas;
    }

    public synchronized List<String> ultimasCartasMuertas() {
        return List.copyOf(ultimasCartasMuertas);
    }
}
