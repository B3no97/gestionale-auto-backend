package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

class ApprovazioneAggregataIvaServiceTest {
    private DocumentoAmministrativoRepository repository;
    private ApprovazioneAggregataIvaService service;
    private DocumentoAmministrativo first;
    private DocumentoAmministrativo second;
    private final LocalDate dal = LocalDate.of(2026, 10, 1);
    private final LocalDate al = LocalDate.of(2026, 12, 31);

    @BeforeEach
    void setUp() {
        repository = mock(DocumentoAmministrativoRepository.class);
        service = new ApprovazioneAggregataIvaService(repository, new ObjectMapper());
        ReflectionTestUtils.setField(service, "enabled", true);
        ReflectionTestUtils.setField(service, "isolated", true);
        first = documento(10L, "TEST-ACQ-1", "{\"riepiloghiIva\":[{\"imponibile\":100,\"imposta\":22}]}");
        second = documento(11L, "TEST-VEN-1", "{\"riepiloghiIva\":[{\"imponibile\":200,\"imposta\":44}]}");
        when(repository.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(dal, al))
            .thenReturn(List.of(first, second));
        when(repository.findAll()).thenReturn(List.of(first, second));
        when(repository.findByIdForUpdate(10L)).thenReturn(Optional.of(first));
        when(repository.findByIdForUpdate(11L)).thenReturn(Optional.of(second));
        when(repository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("admin", "n/a", List.of()));
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    @Test
    void approvalIsDisabledByDefaultUntilIsolatedEnvironmentIsEnabled() {
        ApprovazioneAggregataIvaService disabled = new ApprovazioneAggregataIvaService(repository, new ObjectMapper());
        Map<String, Object> preview = disabled.anteprima(dal, al);
        assertEquals(false, preview.get("abilitata"));
        assertEquals("2026-12-28.28", preview.get("versioneContratto"));
        ReflectionTestUtils.setField(disabled, "enabled", true);
        assertEquals(false, disabled.anteprima(dal, al).get("abilitata"),
            "Il solo flag funzionale non abilita l'approvazione senza attestazione di isolamento.");
        @SuppressWarnings("unchecked")
        List<Long> ids = (List<Long>) preview.get("documentoIds");
        assertThrows(ResponseStatusException.class, () -> disabled.approva(Map.of(
            "dal", dal.toString(), "al", al.toString(), "documentoIds", ids,
            "snapshotHash", preview.get("snapshotHash"), "versioneContratto", "2026-12-28.28", "motivo", "Test blocco default")));
    }

    @Test
    void rifiutaContrattiLegacyPrimaDiQualsiasiScrittura() {
        Map<String,Object> preview=service.anteprima(dal,al);
        @SuppressWarnings("unchecked")
        List<Long> ids=(List<Long>)preview.get("documentoIds");
        assertThrows(ResponseStatusException.class,()->service.approva(Map.of(
            "versioneContratto","2026-12-27.19","dal",dal.toString(),"al",al.toString(),
            "documentoIds",ids,"snapshotHash",preview.get("snapshotHash"),"ttlMinuti",60,"motivo","legacy")));
        assertFalse(service.documentoApprovato(first));
        assertFalse(service.documentoApprovato(second));
    }

    @Test
    void approvalIsScopedAuditedAndExpires() {
        Map<String, Object> preview = service.anteprima(dal, al);
        @SuppressWarnings("unchecked")
        List<Long> ids = (List<Long>) preview.get("documentoIds");
        Map<String, Object> approval = service.approva(Map.of(
            "dal", dal.toString(), "al", al.toString(), "documentoIds", ids,
            "snapshotHash", preview.get("snapshotHash"), "versioneContratto", "2026-12-28.28", "ttlMinuti", 60, "motivo", "Verifica campione TEST"));
        assertEquals("APPROVATA", approval.get("stato"));
        assertTrue(service.documentoApprovato(first));
        assertTrue(service.documentoApprovato(second));
        assertTrue(first.getDatiEstratti().contains("APPROVAZIONE"));
        assertTrue(first.getDatiEstratti().contains("\"snapshotHash\""));
        Map<String, Object> status = service.anteprima(dal, al);
        assertEquals("APPROVATA", status.get("stato"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> details = (List<Map<String, Object>>) status.get("dettaglio");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> audit = (List<Map<String, Object>>) details.get(0).get("audit");
        assertEquals(1, audit.size());
        assertEquals("APPROVAZIONE", audit.get(0).get("azione"));
    }

    @Test
    void changedDocumentInvalidatesApprovalForWholeScope() {
        Map<String, Object> preview = service.anteprima(dal, al);
        @SuppressWarnings("unchecked")
        List<Long> ids = (List<Long>) preview.get("documentoIds");
        service.approva(Map.of("dal", dal.toString(), "al", al.toString(), "documentoIds", ids,
            "snapshotHash", preview.get("snapshotHash"), "versioneContratto", "2026-12-28.28", "motivo", "Approvazione TEST"));
        second.setTotale(new BigDecimal("999.00"));
        assertFalse(service.documentoApprovato(first), "La modifica a un documento invalida l'intero perimetro.");
        assertFalse(service.documentoApprovato(second));
    }

    @Test
    void expiredApprovalIsRejected() throws Exception {
        Map<String, Object> preview = service.anteprima(dal, al);
        @SuppressWarnings("unchecked")
        List<Long> ids = (List<Long>) preview.get("documentoIds");
        service.approva(Map.of("dal", dal.toString(), "al", al.toString(), "documentoIds", ids,
            "snapshotHash", preview.get("snapshotHash"), "versioneContratto", "2026-12-28.28", "motivo", "Test scadenza"));
        var mapper = new ObjectMapper();
        var root = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(first.getDatiEstratti());
        root.with("approvazioneAggregataIva").put("expiresAt", java.time.Instant.now().minusSeconds(10).toString());
        first.setDatiEstratti(mapper.writeValueAsString(root));
        assertFalse(service.documentoApprovato(first));
    }

    @Test
    void staleHashAndDifferentDocumentSetAreRejected() {
        Map<String, Object> preview = service.anteprima(dal, al);
        assertThrows(ResponseStatusException.class, () -> service.approva(Map.of(
            "dal", dal.toString(), "al", al.toString(), "documentoIds", List.of(10L),
            "snapshotHash", preview.get("snapshotHash"), "versioneContratto", "2026-12-28.28", "motivo", "Perimetro incompleto")));
        assertThrows(ResponseStatusException.class, () -> service.approva(Map.of(
            "dal", dal.toString(), "al", al.toString(), "documentoIds", preview.get("documentoIds"),
            "snapshotHash", "hash-obsoleto", "versioneContratto", "2026-12-28.28", "motivo", "Hash non valido")));
    }

    @Test
    void revocationDisablesApprovalAndLeavesAudit() {
        Map<String, Object> preview = service.anteprima(dal, al);
        @SuppressWarnings("unchecked")
        List<Long> ids = (List<Long>) preview.get("documentoIds");
        Map<String, Object> approved = service.approva(Map.of("dal", dal.toString(), "al", al.toString(),
            "documentoIds", ids, "snapshotHash", preview.get("snapshotHash"), "versioneContratto", "2026-12-28.28", "motivo", "Test"));
        service.revoca((String) approved.get("id"), "Revoca di collaudo");
        assertFalse(service.documentoApprovato(first));
        assertTrue(first.getDatiEstratti().contains("REVOCA"));
        Map<String, Object> status = service.anteprima(dal, al);
        assertEquals("DA_APPROVARE", status.get("stato"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> details = (List<Map<String, Object>>) status.get("dettaglio");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> audit = (List<Map<String, Object>>) details.get(0).get("audit");
        assertEquals(2, audit.size());
        assertEquals("REVOCA", audit.get(1).get("azione"));
    }

    private DocumentoAmministrativo documento(Long id, String numero, String json) {
        DocumentoAmministrativo d = new DocumentoAmministrativo();
        d.setId(id);
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setStato(DocumentoAmministrativo.Stato.BOZZA);
        d.setNumeroDocumento(numero);
        d.setDataDocumento(LocalDate.of(2026, 11, 10));
        d.setImponibile(new BigDecimal("100.00"));
        d.setImposta(new BigDecimal("22.00"));
        d.setTotale(new BigDecimal("122.00"));
        d.setDatiEstratti(json);
        return d;
    }
}
