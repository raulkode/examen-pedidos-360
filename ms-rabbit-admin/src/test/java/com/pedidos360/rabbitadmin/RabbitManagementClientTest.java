package com.pedidos360.rabbitadmin;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Verifica las llamadas que se le hacen a la API HTTP de RabbitMQ (sin necesitar un RabbitMQ real). */
class RabbitManagementClientTest {

    private MockRestServiceServer server;
    private RabbitManagementClient cliente;

    @BeforeEach
    void preparar() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        cliente = new RabbitManagementClient(builder, "http://rabbit:15672", "pedidos360", "secreto", "/");
    }

    @Test
    void creaUnaColaConDlqYAutenticaConBasic() {
        server.expect(requestTo("http://rabbit:15672/api/queues/%2F/q.cmd.sms"))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(header("Authorization", "Basic cGVkaWRvczM2MDpzZWNyZXRv"))
                .andExpect(content().json("{\"durable\":true,\"auto_delete\":false,\"arguments\":{"
                        + "\"x-dead-letter-exchange\":\"cmd.dead.dlx\",\"x-dead-letter-routing-key\":\"sms.send\"}}"))
                .andRespond(withNoContent());

        cliente.crearCola(new Dtos.CrearCola("q.cmd.sms", null, "cmd.dead.dlx", "sms.send", null));
        server.verify();
    }

    @Test
    void creaUnExchangeTopicYUnBinding() {
        server.expect(requestTo("http://rabbit:15672/api/exchanges/%2F/cmd.nuevo"))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(content().json("{\"type\":\"topic\",\"durable\":true}"))
                .andRespond(withNoContent());
        server.expect(requestTo("http://rabbit:15672/api/bindings/%2F/e/cmd.nuevo/q/q.cmd.sms"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"routing_key\":\"sms.#\"}"))
                .andRespond(withSuccess());

        cliente.crearExchange(new Dtos.CrearExchange("cmd.nuevo", "topic", true));
        cliente.crearBinding(new Dtos.CrearBinding("cmd.nuevo", "q.cmd.sms", "sms.#"));
        server.verify();
    }

    @Test
    void eliminaUnBindingBuscandoSuPropertiesKey() {
        server.expect(requestTo("http://rabbit:15672/api/bindings/%2F/e/cmd.topic/q/q.cmd.email"))
                .andRespond(withSuccess("[{\"routing_key\":\"otro\",\"properties_key\":\"otro\"},"
                        + "{\"routing_key\":\"email.*\",\"properties_key\":\"email.%2A\"}]", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://rabbit:15672/api/bindings/%2F/e/cmd.topic/q/q.cmd.email/email.%252A"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withNoContent());

        cliente.eliminarBinding("cmd.topic", "q.cmd.email", "email.*");
        server.verify();
    }

    @Test
    void siElBindingNoExisteLoDice() {
        server.expect(requestTo("http://rabbit:15672/api/bindings/%2F/e/cmd.topic/q/q.cmd.email"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> cliente.eliminarBinding("cmd.topic", "q.cmd.email", "x"))
                .isInstanceOf(RabbitManagementClient.BindingNoExiste.class);
    }

    @Test
    void listaExchangesOcultandoLosDeFabrica() {
        server.expect(requestTo("http://rabbit:15672/api/exchanges/%2F"))
                .andRespond(withSuccess("[{\"name\":\"\",\"type\":\"direct\"},{\"name\":\"amq.fanout\",\"type\":\"fanout\"},"
                        + "{\"name\":\"cmd.direct\",\"type\":\"direct\",\"durable\":true}]", MediaType.APPLICATION_JSON));

        List<Dtos.Exchange> exchanges = cliente.exchanges();
        assertThat(exchanges).extracting(Dtos.Exchange::nombre).containsExactly("cmd.direct");
    }

    @Test
    void noPermiteBorrarExchangesDeFabrica() {
        assertThatThrownBy(() -> cliente.eliminarExchange("amq.direct")).isInstanceOf(IllegalArgumentException.class);
    }
}
