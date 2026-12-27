package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.service.CampioneT3Service;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CampioneT3ControllerTest {
    private CampioneT3Service service;
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        service = mock(CampioneT3Service.class);
        mvc = MockMvcBuilders.standaloneSetup(new CampioneT3Controller(service)).build();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void esponeContrattoVersioneRoutePeriodoEBarriereReadOnly() throws Exception {
        mvc.perform(get("/api/iva/campione-t3/contratto"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.versioneEndpoint").value("2026-12-27.22"))
            .andExpect(jsonPath("$.versioneContratto").value("2026-12-27.22"))\n            .andExpect(jsonPath("$.versioneGate").value("2026-12-27.22"))
            .andExpect(jsonPath("$.periodoCanonico").value("PERIODO_FISCALE_CONDIVISO"))
            .andExpect(jsonPath("$.esempioPeriodo").value("2026-T3"))
            .andExpect(jsonPath("$.solaLettura").value(true))
            .andExpect(jsonPath("$.nessunaValidazioneFiscale").value(true));
        verifyNoInteractions(service);
    }

    @Test
    void esponeLaRouteDiSelezioneConPrefissoApiUnaSolaVolta() throws Exception {
        LocalDate dal = LocalDate.of(2026, 7, 1);
        LocalDate al = LocalDate.of(2026, 9, 30);
        when(service.seleziona(dal, al)).thenReturn(Map.of(
            "documenti", List.of(), "totale", 0, "solaLettura", true));

        mvc.perform(get("/api/iva/campione-t3/documenti")
                .param("dal", "2026-07-01").param("al", "2026-09-30"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totale").value(0))
            .andExpect(jsonPath("$.solaLettura").value(true));

        verify(service).seleziona(dal, al);
    }

    @Test
    void esponeLeRouteDiDettaglioEAanteprima() throws Exception {
        when(service.dettaglio(42L)).thenReturn(Map.of("documentoId", 42L, "solaLettura", true));
        when(service.anteprima(42L, null, null, false, false))
            .thenReturn(Map.of("documentoId", 42L, "nessunaValidazioneFiscale", true));

        mvc.perform(get("/api/iva/campione-t3/documenti/42"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.documentoId").value(42));
        mvc.perform(get("/api/iva/campione-t3/documenti/42/anteprima"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.nessunaValidazioneFiscale").value(true));

        verify(service).dettaglio(42L);
        verify(service).anteprima(42L, null, null, false, false);
    }

    @Test
    void esponeLaRouteDiAnteprimaAggregata() throws Exception {
        List<Long> ids=List.of(42L,43L,44L,45L,46L,47L,48L,49L);
        LocalDate dal=LocalDate.of(2026,7,1), al=LocalDate.of(2026,9,30);
        when(service.anteprimaAggregata(ids,dal,al))
            .thenReturn(Map.of("versioneEndpoint","2026-12-27.22","versioneContratto","2026-12-27.22","versioneGate","2026-12-27.22","documentiSelezionati",8,"natura","STIMA_PROPOSTA_NON_CONFERMATA"));

        mvc.perform(post("/api/iva/campione-t3/anteprima-aggregata")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"dal\":\"2026-07-01\",\"al\":\"2026-09-30\",\"documentoIds\":[42,43,44,45,46,47,48,49]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.versioneEndpoint").value("2026-12-27.22"))
            .andExpect(jsonPath("$.versioneContratto").value("2026-12-27.22"))
            .andExpect(jsonPath("$.documentiSelezionati").value(8))
            .andExpect(jsonPath("$.natura").value("STIMA_PROPOSTA_NON_CONFERMATA"));

        verify(service).anteprimaAggregata(ids,dal,al);
    }

    @Test
    void esponeLaRouteDiConfermaSoloCampioneConUtenteAutenticato() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("admin", "n/a"));
        when(service.conferma(eq(42L), anyMap(), eq("admin")))
            .thenReturn(Map.of("origine", "CAMPIONE_T3", "applicato", false));

        mvc.perform(post("/api/iva/campione-t3/documenti/42/conferma-campione")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ruoloPratica\":\"ACQUISTO\",\"provenienzaVerificata\":false}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.origine").value("CAMPIONE_T3"))
            .andExpect(jsonPath("$.applicato").value(false));

        verify(service).conferma(eq(42L), anyMap(), eq("admin"));
    }
}
