package com.pedidos360.admin;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/kafka")
public class KafkaAdminController {

    private final KafkaAdminService service;

    public KafkaAdminController(KafkaAdminService service) {
        this.service = service;
    }

    @GetMapping("/cluster")
    public Dtos.Cluster cluster() {
        return service.cluster();
    }

    @GetMapping("/topics")
    public List<String> topics() {
        return service.listarTopics();
    }

    @GetMapping("/topics/{nombre}")
    public Dtos.Topic topic(@PathVariable("nombre") String nombre) {
        return service.describir(nombre);
    }

    @PostMapping("/topics")
    @ResponseStatus(HttpStatus.CREATED)
    public void crear(@Valid @RequestBody Dtos.CrearTopic peticion) {
        service.crear(peticion);
    }

    @PatchMapping("/topics/{nombre}/config")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void config(@PathVariable("nombre") String nombre, @Valid @RequestBody Dtos.CambiarConfig peticion) {
        service.cambiarConfig(nombre, peticion.config());
    }

    @PutMapping("/topics/{nombre}/particiones")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void particiones(@PathVariable("nombre") String nombre,
                            @Valid @RequestBody Dtos.CambiarParticiones peticion) {
        service.aumentarParticiones(nombre, peticion.total());
    }

    @DeleteMapping("/topics/{nombre}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void eliminar(@PathVariable("nombre") String nombre) {
        service.eliminar(nombre);
    }

    @GetMapping("/grupos")
    public List<String> grupos() {
        return service.listarGrupos();
    }

    @GetMapping("/grupos/{id}")
    public Dtos.Grupo grupo(@PathVariable("id") String id) {
        return service.describirGrupo(id);
    }

    @DeleteMapping("/grupos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void eliminarGrupo(@PathVariable("id") String id) {
        service.eliminarGrupo(id);
    }
}
