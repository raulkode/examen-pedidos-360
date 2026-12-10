package com.pedidos360.rabbitadmin;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Colas, exchanges y bindings del clúster RabbitMQ. Solo ADMIN. */
@RestController
@RequestMapping("/api/rabbit")
public class RabbitAdminController {

    private final RabbitManagementClient rabbit;

    public RabbitAdminController(RabbitManagementClient rabbit) {
        this.rabbit = rabbit;
    }

    @GetMapping("/resumen")
    public Dtos.Resumen resumen() {
        return rabbit.resumen();
    }

    @GetMapping("/nodos")
    public List<Dtos.Nodo> nodos() {
        return rabbit.nodos();
    }

    @GetMapping("/colas")
    public List<Dtos.Cola> colas() {
        return rabbit.colas();
    }

    @PostMapping("/colas")
    @ResponseStatus(HttpStatus.CREATED)
    public void crearCola(@Valid @RequestBody Dtos.CrearCola peticion) {
        rabbit.crearCola(peticion);
    }

    @DeleteMapping("/colas/{nombre}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void eliminarCola(@PathVariable("nombre") String nombre) {
        rabbit.eliminarCola(nombre);
    }

    @DeleteMapping("/colas/{nombre}/mensajes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void vaciarCola(@PathVariable("nombre") String nombre) {
        rabbit.vaciarCola(nombre);
    }

    @GetMapping("/exchanges")
    public List<Dtos.Exchange> exchanges() {
        return rabbit.exchanges();
    }

    @PostMapping("/exchanges")
    @ResponseStatus(HttpStatus.CREATED)
    public void crearExchange(@Valid @RequestBody Dtos.CrearExchange peticion) {
        rabbit.crearExchange(peticion);
    }

    @DeleteMapping("/exchanges/{nombre}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void eliminarExchange(@PathVariable("nombre") String nombre) {
        rabbit.eliminarExchange(nombre);
    }

    @GetMapping("/bindings")
    public List<Dtos.Binding> bindings() {
        return rabbit.bindings();
    }

    @PostMapping("/bindings")
    @ResponseStatus(HttpStatus.CREATED)
    public void crearBinding(@Valid @RequestBody Dtos.CrearBinding peticion) {
        rabbit.crearBinding(peticion);
    }

    @DeleteMapping("/bindings")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void eliminarBinding(@RequestParam("exchange") String exchange, @RequestParam("cola") String cola,
                                @RequestParam(value = "routingKey", defaultValue = "") String routingKey) {
        rabbit.eliminarBinding(exchange, cola, routingKey);
    }
}
