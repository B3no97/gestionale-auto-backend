package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.iva.dto.RegolaClassificazioneIvaRequest;
import com.example.gestionale_auto.iva.model.RegolaClassificazioneIva;
import com.example.gestionale_auto.iva.repository.RegolaClassificazioneIvaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.junit.jupiter.api.AfterEach;

class RegoleClassificazioneIvaServiceTest {
    private final RegolaClassificazioneIvaRepository rules = mock(RegolaClassificazioneIvaRepository.class);
    private final DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
    private final RegoleClassificazioneIvaService service = new RegoleClassificazioneIvaService(rules, documents, new ObjectMapper());

    @AfterEach void clearSecurityContext(){ SecurityContextHolder.clearContext(); }

    private void approvatoreConfigurato(String username){
        ReflectionTestUtils.setField(service,"approvatoreUsername","simone");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(username,"test"));
    }

    private RegolaClassificazioneIvaRequest request() {
        return new RegolaClassificazioneIvaRequest("Spese officina", "01234567890", "ACQUISTO",
            "TD01", "N4", new BigDecimal("22.000"), "manutenzione", null,
            "ORDINARIO", "SPESA_INDETRAIBILE", BigDecimal.ZERO, 10, null, null);
    }

    @Test void rifiutaTrattamentoEClassificazioneIncoerenti() {
        var invalid = new RegolaClassificazioneIvaRequest("Regola incoerente", null, "ACQUISTO",
            "TD01", "N4", new BigDecimal("22"), null, null, "ESENTE", "SPESA_DETRAIBILE",
            new BigDecimal("100"), 10, null, null);
        assertThrows(ResponseStatusException.class, () -> service.crea(invalid));
        verify(rules, never()).save(any());
    }

    @Test void pivaFornitoreSegueDirezioneE_NONCorrispondeSePresenteSoloNelCliente() throws Exception {
        RegolaClassificazioneIva rule = new RegolaClassificazioneIva();
        rule.setId(21L); rule.setStato(RegolaClassificazioneIva.Stato.BOZZA); rule.setPriorita(10);
        rule.setPivaFornitore("01234567890"); rule.setDirezione("ACQUISTO"); rule.setTipoDocumento("TD01");
        rule.setNatura("N4"); rule.setAliquota(new BigDecimal("22"));
        when(rules.findById(21L)).thenReturn(Optional.of(rule));
        DocumentoAmministrativo match = new DocumentoAmministrativo(); match.setId(101L);
        match.setDataDocumento(java.time.LocalDate.of(2026,7,3));
        match.setDatiEstratti("""
            {"cedentePrestatore":{"partitaIva":"01234567890"},"cessionarioCommittente":{"partitaIva":"99999999999"},
             "campiDocumento":{"direzioneSuggerita":"ACQUISTO","tipoDocumento":"TD01",
               "datiBeniServiziCompleti":{"DettaglioLinee":[{"Descrizione":"manutenzione"}]}},
             "riepiloghiIva":[{"natura":"N4","aliquotaIva":"22.00"}]}
            """);
        DocumentoAmministrativo falseMatch = new DocumentoAmministrativo(); falseMatch.setId(102L);
        falseMatch.setDataDocumento(java.time.LocalDate.of(2026,7,4));
        falseMatch.setDatiEstratti("""
            {"cedentePrestatore":{"partitaIva":"88888888888"},"cessionarioCommittente":{"partitaIva":"01234567890"},
             "campiDocumento":{"direzioneSuggerita":"ACQUISTO","tipoDocumento":"TD01",
               "datiBeniServiziCompleti":{"DettaglioLinee":[{"Descrizione":"manutenzione"}]}},
             "riepiloghiIva":[{"natura":"N4","aliquotaIva":"22.00"}]}
            """);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            any(LocalDate.class), any(LocalDate.class), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(match,falseMatch), PageRequest.of(0,50), 2));
        var preview = service.anteprima(21L);
        assertEquals(1, preview.get("documentiCoinvolti"));
        @SuppressWarnings("unchecked") List<Map<String,Object>> rows = (List<Map<String,Object>>) preview.get("anteprima");
        assertEquals(101L, rows.get(0).get("documentoId"));
    }

    @Test void regolaN5SupervisionataRichiedeVeicoloEsistenteDirezioneEZeroDetraibilita() {
        var invalid = new RegolaClassificazioneIvaRequest("N5 senza veicolo", "01234567890", "ACQUISTO",
            "TD01", "N5", BigDecimal.ZERO, "veicolo", null, "REGIME_MARGINE",
            "ACQUISTO_VEICOLO_MARGINE", BigDecimal.ZERO, 10, null, null);
        assertThrows(ResponseStatusException.class, () -> service.crea(invalid));
        var autos = mock(com.example.gestionale_auto.repository.AutoRepository.class);
        ReflectionTestUtils.setField(service,"autoRepository",autos);
        when(autos.existsById(77L)).thenReturn(true);
        when(rules.save(any())).thenAnswer(inv -> inv.getArgument(0));
        var valid = new RegolaClassificazioneIvaRequest("N5 veicolo 77", "01234567890", "ACQUISTO",
            "TD01", "N5", BigDecimal.ZERO, "veicolo", 77L, "REGIME_MARGINE",
            "ACQUISTO_VEICOLO_MARGINE", BigDecimal.ZERO, 10, null, null);
        RegolaClassificazioneIva draft = service.crea(valid);
        assertEquals(RegolaClassificazioneIva.Stato.BOZZA,draft.getStato());
        assertEquals(77L,draft.getVeicoloId());
        assertEquals("REGIME_MARGINE",draft.getTrattamento());
        verify(autos).existsById(77L);
    }

    @Test void nuovaRegolaNasceSempreBozzaENonAttiva() {
        when(rules.save(any())).thenAnswer(inv -> inv.getArgument(0));
        RegolaClassificazioneIva saved = service.crea(request());
        assertEquals(RegolaClassificazioneIva.Stato.BOZZA, saved.getStato());
        assertEquals(1, saved.getVersione());
        assertNull(saved.getApprovataDa());
        verify(rules, never()).findAllByStatoOrderByPrioritaAsc(RegolaClassificazioneIva.Stato.ATTIVA);
    }

    @Test void approvazioneRichiedeConfermaEsplicitaEScriveAudit() {
        RegolaClassificazioneIva draft = new RegolaClassificazioneIva();
        draft.setId(7L); draft.setCodiceRegola("R-7"); draft.setVersione(1);
        draft.setNome("Regola test"); draft.setStato(RegolaClassificazioneIva.Stato.BOZZA);
        approvatoreConfigurato("simone");
        when(rules.findById(7L)).thenReturn(Optional.of(draft));
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            any(LocalDate.class), any(LocalDate.class), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0,50), 0));
        when(rules.save(any())).thenAnswer(inv -> inv.getArgument(0));
        assertThrows(ResponseStatusException.class, () -> service.approva(7L, "approvo"));
        RegolaClassificazioneIva approved = service.approva(7L, "APPROVO COME SIMONE");
        assertEquals(RegolaClassificazioneIva.Stato.APPROVATA, approved.getStato());
        assertNotNull(approved.getApprovataIl());
        assertTrue(approved.getAuditJson().contains("APPROVATA"));
    }

    @Test void approvazioneRifiutaAccountDiversoDaSimone() {
        approvatoreConfigurato("muse");
        assertThrows(ResponseStatusException.class, () -> service.approva(99L, "APPROVO COME SIMONE"));
        verify(rules, never()).save(any());
    }

    @Test void approvazioneRifiutataSeAccountSimoneNonConfigurato() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("simone","test"));
        ReflectionTestUtils.setField(service,"approvatoreUsername","");
        assertThrows(ResponseStatusException.class, () -> service.approva(99L, "APPROVO COME SIMONE"));
        verify(rules, never()).save(any());
    }

    @Test void bozzaNonAttivabileDirettamente() {
        RegolaClassificazioneIva draft = new RegolaClassificazioneIva();
        draft.setId(8L); draft.setStato(RegolaClassificazioneIva.Stato.BOZZA);
        when(rules.findById(8L)).thenReturn(Optional.of(draft));
        assertThrows(ResponseStatusException.class, () -> service.attiva(8L, null));
        verify(rules, never()).save(any());
    }

    @Test void conflittoStessaPrioritaECriteriBloccaAttivazione() {
        RegolaClassificazioneIva approved = new RegolaClassificazioneIva();
        approved.setId(9L); approved.setStato(RegolaClassificazioneIva.Stato.APPROVATA);
        approved.setPriorita(10); approved.setValidaDal(java.time.LocalDate.of(2026,1,1));
        approved.setValidaAl(java.time.LocalDate.of(2026,12,31)); approved.setNatura("N4");
        RegolaClassificazioneIva active = new RegolaClassificazioneIva();
        active.setId(10L); active.setStato(RegolaClassificazioneIva.Stato.ATTIVA);
        active.setPriorita(10); active.setValidaDal(java.time.LocalDate.of(2026,6,1));
        active.setValidaAl(java.time.LocalDate.of(2027,5,31)); active.setNatura("N4");
        when(rules.findById(9L)).thenReturn(Optional.of(approved));
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(any(), any(), any()))
            .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0,50), 0));
        when(rules.findAllByStatoOrderByPrioritaAsc(RegolaClassificazioneIva.Stato.ATTIVA)).thenReturn(List.of(active));
        String fingerprint = service.anteprima(9L).get("fingerprint").toString();
        assertThrows(ResponseStatusException.class, () -> service.attiva(9L, fingerprint));
        verify(rules, never()).save(any());
    }
}
