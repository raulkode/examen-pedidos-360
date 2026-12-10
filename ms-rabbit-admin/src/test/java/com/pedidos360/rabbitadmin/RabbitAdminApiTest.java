package com.pedidos360.rabbitadmin;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class RabbitAdminApiTest {

    @Autowired
    MockMvc mvc;

    @MockBean
    JwtDecoder jwtDecoder;

    @MockBean
    RabbitManagementClient rabbit;

    private static RequestPostProcessor admin() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    @Test
    void sinTokenEs401YConOtroRolEs403() throws Exception {
        mvc.perform(get("/api/rabbit/colas")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/rabbit/colas").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CLIENTE"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void elAdminListaLasColas() throws Exception {
        when(rabbit.colas()).thenReturn(List.of(new Dtos.Cola("q.cmd.email", "running", 0, 1, "rabbit@rabbit1", true, "ha-all", java.util.Map.of())));
        mvc.perform(get("/api/rabbit/colas").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].nombre").value("q.cmd.email"));
    }

    @Test
    void creaYEliminaColas() throws Exception {
        mvc.perform(post("/api/rabbit/colas").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"q.cmd.sms\",\"deadLetterExchange\":\"cmd.dead.dlx\"}"))
                .andExpect(status().isCreated());
        mvc.perform(delete("/api/rabbit/colas/q.cmd.sms").with(admin())).andExpect(status().isNoContent());
        verify(rabbit).eliminarCola("q.cmd.sms");
    }

    @Test
    void rechazaUnNombreDeColaInvalidoYUnTipoDeExchangeInvalido() throws Exception {
        mvc.perform(post("/api/rabbit/colas").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"mala cola!\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/rabbit/exchanges").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"cmd.x\",\"tipo\":\"raro\"}"))
                .andExpect(status().isBadRequest());
    }
}
