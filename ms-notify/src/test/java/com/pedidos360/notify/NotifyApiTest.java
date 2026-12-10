package com.pedidos360.notify;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sin broker: los listeners no arrancan y solo se prueba la seguridad y la validación. */
@SpringBootTest(properties = {"spring.rabbitmq.listener.simple.auto-startup=false"})
@AutoConfigureMockMvc
class NotifyApiTest {

    @Autowired
    MockMvc mvc;

    @MockBean
    JwtDecoder jwtDecoder;

    @Test
    void sinTokenEs401YConOtroRolEs403() throws Exception {
        mvc.perform(get("/api/notify/estado")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/notify/estado").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_OPERADOR"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void laPruebaConUnaColaInvalidaEs400() throws Exception {
        mvc.perform(post("/api/notify/prueba").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"cola\":\"otra\",\"fallar\":false}"))
                .andExpect(status().isBadRequest());
    }
}
