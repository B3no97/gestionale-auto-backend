package com.example.gestionale_auto.controller;

import com.example.gestionale_auto.service.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuthControllerVersionTest {
    @Test
    void esponeVersioneApi21SenzaCacheECommitRuntime() throws Exception {
        MockMvc mvc=MockMvcBuilders.standaloneSetup(new AuthController(mock(AuthService.class))).build();
        mvc.perform(get("/api/auth/version"))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
            .andExpect(jsonPath("$.apiVersion").value("2026-12-27.27"))
            .andExpect(jsonPath("$.buildVersion").value("2026-12-27.27"))
            .andExpect(jsonPath("$.status").value("UP"))
            .andExpect(jsonPath("$.commit").exists());
    }
}
