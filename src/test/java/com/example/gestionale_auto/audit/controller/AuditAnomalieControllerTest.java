package com.example.gestionale_auto.audit.controller;

import com.example.gestionale_auto.audit.service.AuditAnomalieService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.Map;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuditAnomalieControllerTest {
    private AuditAnomalieService service;
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        service = mock(AuditAnomalieService.class);
        mvc = MockMvcBuilders.standaloneSetup(new AuditAnomalieController(service)).build();
    }

    @Test
    void esponeEndpointConIntervalloEsplicitoEContrattoVersionato() throws Exception {
        LocalDate dal = LocalDate.of(2026, 7, 1);
        LocalDate al = LocalDate.of(2026, 9, 30);
        when(service.analizza(dal, al)).thenReturn(Map.of(
            "dal", dal, "al", al, "statoAudit", "COMPLETATO",
            "versioneEndpoint", "2026-12-27.2", "solaLettura", true));

        mvc.perform(get("/api/audit/anomalie")
                .param("dal", "2026-07-01")
                .param("al", "2026-09-30"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statoAudit").value("COMPLETATO"))
            .andExpect(jsonPath("$.versioneEndpoint").value("2026-12-27.2"))
            .andExpect(jsonPath("$.solaLettura").value(true));

        verify(service).analizza(dal, al);
    }

    @Test
    void rifiutaDateNonValide() throws Exception {
        mvc.perform(get("/api/audit/anomalie").param("dal", "2026-13-01").param("al", "2026-09-30"))
            .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
