package com.pedidos360.rabbitadmin;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Administra el clúster RabbitMQ a través de la API HTTP del plugin de administración (puerto 15672).
 * Cualquier nodo del clúster responde por todos: colas, exchanges y bindings son del clúster, no de un nodo.
 */
@Service
public class RabbitManagementClient {

    private final RestClient http;
    private final String vhost;

    public RabbitManagementClient(RestClient.Builder builder,
                                  @Value("${pedidos360.rabbit.management-url}") String url,
                                  @Value("${pedidos360.rabbit.username}") String usuario,
                                  @Value("${pedidos360.rabbit.password}") String clave,
                                  @Value("${pedidos360.rabbit.vhost:/}") String vhost) {
        String basic = Base64.getEncoder().encodeToString((usuario + ":" + clave).getBytes(StandardCharsets.UTF_8));
        this.http = builder.baseUrl(url).defaultHeader("Authorization", "Basic " + basic).build();
        this.vhost = vhost;
    }

    // ---------- consultas ----------

    public Dtos.Resumen resumen() {
        JsonNode o = http.get().uri("/api/overview").retrieve().body(JsonNode.class);
        JsonNode nodos = http.get().uri("/api/nodes").retrieve().body(JsonNode.class);
        long mensajes = o.path("queue_totals").path("messages").asLong(0);
        return new Dtos.Resumen(o.path("cluster_name").asText(), o.path("rabbitmq_version").asText(),
                nodos.size(), colas().size(), exchanges().size(), mensajes);
    }

    public List<Dtos.Nodo> nodos() {
        JsonNode nodos = http.get().uri("/api/nodes").retrieve().body(JsonNode.class);
        List<Dtos.Nodo> lista = new ArrayList<>();
        nodos.forEach(n -> lista.add(new Dtos.Nodo(n.path("name").asText(), n.path("running").asBoolean(),
                n.path("mem_used").asLong(), n.path("disk_free").asLong())));
        return lista;
    }

    public List<Dtos.Cola> colas() {
        JsonNode colas = http.get().uri("/api/queues/{vhost}", vhost).retrieve().body(JsonNode.class);
        List<Dtos.Cola> lista = new ArrayList<>();
        colas.forEach(c -> {
            Map<String, Object> args = new LinkedHashMap<>();
            c.path("arguments").fields().forEachRemaining(e -> args.put(e.getKey(), e.getValue().isNumber()
                    ? e.getValue().numberValue() : e.getValue().asText()));
            lista.add(new Dtos.Cola(c.path("name").asText(), c.path("state").asText("?"), c.path("messages").asLong(0),
                    c.path("consumers").asLong(0), c.path("node").asText(""), c.path("durable").asBoolean(),
                    c.path("policy").asText(""), args));
        });
        return lista;
    }

    public List<Dtos.Exchange> exchanges() {
        JsonNode exchanges = http.get().uri("/api/exchanges/{vhost}", vhost).retrieve().body(JsonNode.class);
        List<Dtos.Exchange> lista = new ArrayList<>();
        exchanges.forEach(e -> {
            String nombre = e.path("name").asText();
            if (!nombre.isEmpty() && !nombre.startsWith("amq.")) { // se ocultan los de fábrica
                lista.add(new Dtos.Exchange(nombre, e.path("type").asText(), e.path("durable").asBoolean()));
            }
        });
        return lista;
    }

    public List<Dtos.Binding> bindings() {
        JsonNode bindings = http.get().uri("/api/bindings/{vhost}", vhost).retrieve().body(JsonNode.class);
        List<Dtos.Binding> lista = new ArrayList<>();
        bindings.forEach(b -> {
            if (!b.path("source").asText().isEmpty()) { // el exchange por defecto ("") enlaza cada cola consigo misma
                lista.add(new Dtos.Binding(b.path("source").asText(), b.path("destination").asText(),
                        b.path("destination_type").asText(), b.path("routing_key").asText()));
            }
        });
        return lista;
    }

    // ---------- creación ----------

    public void crearCola(Dtos.CrearCola c) {
        Map<String, Object> args = new LinkedHashMap<>();
        if (c.deadLetterExchange() != null && !c.deadLetterExchange().isBlank()) {
            args.put("x-dead-letter-exchange", c.deadLetterExchange());
            if (c.deadLetterRoutingKey() != null && !c.deadLetterRoutingKey().isBlank()) {
                args.put("x-dead-letter-routing-key", c.deadLetterRoutingKey());
            }
        }
        if (c.ttlMs() != null) {
            args.put("x-message-ttl", c.ttlMs());
        }
        http.put().uri("/api/queues/{vhost}/{nombre}", vhost, c.nombre())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("durable", c.durable() == null || c.durable(), "auto_delete", false, "arguments", args))
                .retrieve().toBodilessEntity();
    }

    public void crearExchange(Dtos.CrearExchange e) {
        http.put().uri("/api/exchanges/{vhost}/{nombre}", vhost, e.nombre())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("type", e.tipo(), "durable", e.durable() == null || e.durable(),
                        "auto_delete", false, "internal", false, "arguments", Map.of()))
                .retrieve().toBodilessEntity();
    }

    public void crearBinding(Dtos.CrearBinding b) {
        http.post().uri("/api/bindings/{vhost}/e/{exchange}/q/{cola}", vhost, b.exchange(), b.cola())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("routing_key", b.routingKey() == null ? "" : b.routingKey(), "arguments", Map.of()))
                .retrieve().toBodilessEntity();
    }

    // ---------- eliminación ----------

    public void eliminarCola(String nombre) {
        http.delete().uri("/api/queues/{vhost}/{nombre}", vhost, nombre).retrieve().toBodilessEntity();
    }

    public void vaciarCola(String nombre) {
        http.delete().uri("/api/queues/{vhost}/{nombre}/contents", vhost, nombre).retrieve().toBodilessEntity();
    }

    public void eliminarExchange(String nombre) {
        if (nombre.startsWith("amq.")) {
            throw new IllegalArgumentException("Los exchanges de fábrica (amq.*) no se pueden eliminar");
        }
        http.delete().uri("/api/exchanges/{vhost}/{nombre}", vhost, nombre).retrieve().toBodilessEntity();
    }

    /** Un binding se identifica por su "properties_key": hay que buscarlo antes de borrarlo. */
    public void eliminarBinding(String exchange, String cola, String routingKey) {
        JsonNode entre = http.get().uri("/api/bindings/{vhost}/e/{exchange}/q/{cola}", vhost, exchange, cola)
                .retrieve().body(JsonNode.class);
        String clave = null;
        for (JsonNode b : entre) {
            if (b.path("routing_key").asText().equals(routingKey == null ? "" : routingKey)) {
                clave = b.path("properties_key").asText();
                break;
            }
        }
        if (clave == null) {
            throw new BindingNoExiste("No existe un binding " + exchange + " -> " + cola + " con routing key '" + routingKey + "'");
        }
        http.delete().uri("/api/bindings/{vhost}/e/{exchange}/q/{cola}/{clave}", vhost, exchange, cola, clave)
                .retrieve().toBodilessEntity();
    }

    public static class BindingNoExiste extends RuntimeException {
        public BindingNoExiste(String mensaje) {
            super(mensaje);
        }
    }
}
