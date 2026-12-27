package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.service.ApprovazioneAggregataIvaService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ApprovazioneAggregataIvaControllerTest {
    @Test
    void esponeAnteprimaApprovazioneERevocaConContrattoEsplicito() throws Exception {
        ApprovazioneAggregataIvaService service = mock(ApprovazioneAggregataIvaService.class);
        MockMvc mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders
            .standaloneSetup(new ApprovazioneAggregataIvaController(service)).build();
        when(service.anteprima(LocalDate.of(2026, 7, 1), LocalDate.of(2026, 9, 30)))
            .thenReturn(Map.of("versioneEndpoint", "2026-12-27.21", "versioneContratto", "2026-12-27.21", "stato", "DA_APPROVARE", "documenti", 2, "snapshotHash", "sha256-test"));
        when(service.approva(any())).thenReturn(Map.of("id", "approval-test", "stato", "APPROVATA"));
        when(service.revoca(anyString(), anyString())).thenReturn(Map.of("id", "approval-test", "stato", "REVOCATA"));

        mvc.perform(get("/api/iva/revisione/anteprima-aggregata/approvazione")
                .param("dal", "2026-07-01").param("al", "2026-09-30"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.stato").value("DA_APPROVARE"))
            .andExpect(jsonPath("$.snapshotHash").value("sha256-test"));

        mvc.perform(post("/api/iva/revisione/anteprima-aggregata/approvazione")
                .contentType("application/json")
                .content("{\"dal\":\"2026-07-01\",\"al\":\"2026-09-30\",\"documentoIds\":[1,2],\"snapshotHash\":\"sha256-test\",\"versioneContratto\":\"2026-12-27.21\",\"ttlMinuti\":60,\"motivo\":\"TEST\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.stato").value("APPROVATA"));

        mvc.perform(post("/api/iva/revisione/anteprima-aggregata/approvazione/approval-test/revoca")
                .contentType("application/json").content("{\"motivo\":\"TEST revoca\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.stato").value("REVOCATA"));

        verify(service).anteprima(LocalDate.of(2026, 7, 1), LocalDate.of(2026, 9, 30));
        verify(service).approva(any());
        verify(service).revoca("approval-test", "TEST revoca");
    }
}
