package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.CompilazioneManualeBozzaRequest;
import com.example.gestionale_auto.amministrazione.dto.CompilazioneManualeConfermaRequest;
import com.example.gestionale_auto.amministrazione.model.AllegatoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.repository.AllegatoAmministrativoRepository;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CompilazioneManualeAttiServiceTest {
    @Mock ImportazioneDocumentaleRepository importazioni;
    @Mock DocumentoAmministrativoRepository documenti;
    @Mock AllegatoAmministrativoRepository allegati;
    @Mock AutoRepository auto;
    @Mock StorageDocumentiService storage;

    private final ObjectMapper mapper = new ObjectMapper();
    private CompilazioneManualeAttiService service;

    @BeforeEach
    void setUp() {
        service = new CompilazioneManualeAttiService(importazioni, documenti, allegati, auto, storage, mapper);
    }

    @Test
    void acquisizionePdfSalvaInCodaSenzaInvocareOcr() throws Exception {
        MockMultipartFile file = pdf("atto-sintetico.pdf");
        when(importazioni.findAllBySha256(anyString())).thenReturn(List.of());
        when(storage.salva(file)).thenReturn("r2:amministrazione/test/atto-sintetico.pdf");
        when(importazioni.saveAndFlush(any())).thenAnswer(invocation -> {
            ImportazioneDocumentale entity = invocation.getArgument(0);
            entity.setId(71L);
            return entity;
        });

        var result = service.acquisisci(file);

        assertEquals(71L, result.importazioneId());
        assertEquals("DA_REVISIONARE", result.stato());
        assertFalse(result.duplicato());
        ArgumentCaptor<ImportazioneDocumentale> captor = ArgumentCaptor.forClass(ImportazioneDocumentale.class);
        verify(importazioni).saveAndFlush(captor.capture());
        ImportazioneDocumentale saved = captor.getValue();
        assertEquals(ImportazioneDocumentale.Stato.DA_REVISIONARE, saved.getStato());
        assertEquals("application/pdf", saved.getTipoContenuto());
        JsonNode preview = mapper.readTree(saved.getAnteprimaJson());
        assertEquals("MANUALE_NON_ESEGUITO", preview.path("metodoEstrazione").asText());
        assertEquals(1, preview.path("compilazioneManuale").path("versione").asInt());
        verifyNoInteractions(auto, documenti, allegati);
    }

    @Test
    void acquisizioneStessoHashRestituisceImportazioneEsistente() throws Exception {
        ImportazioneDocumentale existing = revisione(72L);
        existing.setSha256("same-hash");
        existing.setCreatoIl(Instant.parse("2026-12-28T10:00:00Z"));
        MockMultipartFile file = pdf("duplicato.pdf");
        when(importazioni.findAllBySha256(anyString())).thenReturn(List.of(existing));

        // The hash is calculated from this fixture; the repository lookup is deliberately stubbed.
        var result = service.acquisisci(file);

        assertEquals(72L, result.importazioneId());
        assertFalse(result.duplicato());
        assertTrue(result.idempotente());
        verifyNoInteractions(storage);
    }

    @Test
    void bozzaManualeUsaVersioneOttimisticaEConservaOrigine() throws Exception {
        ImportazioneDocumentale entity = revisione(73L);
        when(importazioni.findByIdForUpdate(73L)).thenReturn(Optional.of(entity));
        when(importazioni.save(entity)).thenReturn(entity);
        CompilazioneManualeBozzaRequest request = new CompilazioneManualeBozzaRequest(
            1L, Map.of("targa", "AB123CD", "dataAtto", "2026-06-17"),
            Map.of("targa", "MANUALE", "dataAtto", "MANUALE"),
            Map.of("targa", "Trascrizione sul frontespizio", "dataAtto", "Data stampata nell'atto"));

        var result = service.salvaBozza(73L, request);

        assertEquals(2L, result.versione());
        JsonNode draft = mapper.readTree(entity.getAnteprimaJson()).path("compilazioneManuale");
        assertEquals("AB123CD", draft.path("campi").path("targa").path("valore").asText());
        assertEquals("MANUALE", draft.path("campi").path("targa").path("origine").asText());
        assertEquals("2026-06-17", draft.path("campi").path("dataAtto").path("valore").asText());
    }

    @Test
    void bozzaConVersioneObsoletaRestituisceConflitto() {
        ImportazioneDocumentale entity = revisione(74L);
        when(importazioni.findByIdForUpdate(74L)).thenReturn(Optional.of(entity));
        var request = new CompilazioneManualeBozzaRequest(2L, Map.of("targa", "AB123CD"), Map.of(), Map.of());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.salvaBozza(74L, request));

        assertEquals(409, ex.getStatusCode().value());
        verify(importazioni, never()).save(any());
    }

    @Test
    void confermaCreaUnSoloAttoAllegaOriginaleEScludeAmmissioneAutomaticaAlMargine() throws Exception {
        ImportazioneDocumentale entity = revisione(75L);
        entity.setPercorsoStorage("r2:amministrazione/test/originale.pdf");
        entity.setSha256("f".repeat(64));
        entity.setDimensioneBytes(128);
        entity.setNomeOriginale("atto-sintetico.pdf");
        entity.setAnteprimaJson(previewWithDraft());
        when(importazioni.findByIdForUpdate(75L)).thenReturn(Optional.of(entity));
        when(documenti.findAllByDatiEstrattiContaining(anyString())).thenReturn(List.of());
        when(auto.findByTargaIgnoreCase("AB123CD")).thenReturn(Optional.empty());
        AtomicReference<DocumentoAmministrativo> savedDocument = new AtomicReference<>();
        when(documenti.saveAndFlush(any())).thenAnswer(invocation -> {
            DocumentoAmministrativo doc = invocation.getArgument(0);
            doc.setId(901L);
            savedDocument.set(doc);
            return doc;
        });
        when(allegati.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(importazioni.save(entity)).thenReturn(entity);
        var created = service.conferma(75L, new CompilazioneManualeConfermaRequest(1L));

        assertEquals(901L, created.documentoId());
        assertEquals("REGISTRATA", created.stato());
        assertFalse(created.duplicato());
        assertFalse(created.idempotente());
        DocumentoAmministrativo saved = savedDocument.get();
        assertEquals(DocumentoAmministrativo.Tipo.ATTO_ACQUISTO, saved.getTipo());
        assertEquals(DocumentoAmministrativo.Stato.REGISTRATO, saved.getStato());
        assertEquals(new BigDecimal("650.00"), saved.getTotale());
        assertEquals("2026-06-17", saved.getDataDocumento().toString());
        ArgumentCaptor<AllegatoAmministrativo> attachment = ArgumentCaptor.forClass(AllegatoAmministrativo.class);
        verify(allegati).save(attachment.capture());
        assertEquals("r2:amministrazione/test/originale.pdf", attachment.getValue().getPercorsoStorage());
        assertNull(entity.getPercorsoStorage());
        assertEquals(ImportazioneDocumentale.Stato.REGISTRATA, entity.getStato());
        assertEquals(901L, entity.getDocumentoId());
        JsonNode snapshot = mapper.readTree(saved.getDatiEstratti()).path("confermaManuale");
        assertEquals("DA_VERIFICARE", snapshot.path("classificazioneFiscale").asText());
        assertFalse(snapshot.path("ammissioneAutomaticaMargine").asBoolean());
        assertEquals("MANUALE", snapshot.path("campiFinali").path("prezzo").path("origine").asText());
        assertEquals("NON_DOCUMENTATO", snapshot.path("campiFinali").path("pagamento").path("origine").asText());

        var replay = service.conferma(75L, new CompilazioneManualeConfermaRequest(999L));
        assertEquals(created.documentoId(), replay.documentoId());
        assertFalse(replay.duplicato());
        assertTrue(replay.idempotente());
        verify(documenti, times(1)).saveAndFlush(any());
        verify(allegati, times(1)).save(any());
    }

    @Test
    void confermaRifiutaCampiEssenzialiMancanti() {
        ImportazioneDocumentale entity = revisione(76L);
        when(importazioni.findByIdForUpdate(76L)).thenReturn(Optional.of(entity));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.conferma(76L, new CompilazioneManualeConfermaRequest(1L)));

        assertEquals(400, ex.getStatusCode().value());
        verifyNoInteractions(documenti, allegati, auto);
    }

    @Test
    void bozzaSiInizializzaSuPdfGiaInCodaEGetRestituisceVersionePersistita() throws Exception {
        ImportazioneDocumentale entity = revisione(81L);
        ObjectNode root = mapper.createObjectNode();
        root.put("formato", "PDF_ATTO_ACQUISTO");
        ObjectNode document = root.putObject("campiDocumento");
        ObjectNode evidence = document.putObject("campiConEvidenza");
        evidence.putObject("prezzo").putArray("candidati").addObject().put("valore", "650.00");
        root.putObject("veicolo");
        entity.setAnteprimaJson(root.toString());
        when(importazioni.findByIdForUpdate(81L)).thenReturn(Optional.of(entity));
        when(importazioni.save(entity)).thenReturn(entity);
        when(importazioni.findById(81L)).thenReturn(Optional.of(entity));

        var updated = service.salvaBozza(81L, new CompilazioneManualeBozzaRequest(1L,
            Map.of("prezzo", "650.00"), Map.of("prezzo", "OCR_CONFERMATO"), Map.of()));
        var reloaded = service.leggiBozza(81L);

        assertEquals(2L, updated.versione());
        assertEquals(2L, reloaded.versione());
        assertEquals("OCR_CONFERMATO", ((Map<?, ?>) reloaded.campi().get("prezzo")).get("origine"));
        assertEquals("650.00", ((Map<?, ?>) reloaded.campi().get("prezzo")).get("valore"));
    }

    @Test
    void bozzaManualeNonRichiedeUnRiferimentoDiPaginaQuandoNonEsisteUnAllegato() throws Exception {
        ImportazioneDocumentale entity = manualeSenzaPdf(78L);
        when(importazioni.findByIdForUpdate(78L)).thenReturn(Optional.of(entity));
        when(importazioni.save(entity)).thenReturn(entity);
        var request = new CompilazioneManualeBozzaRequest(1L,
            Map.of("denominazioneVenditore", "Mario Rossi", "denominazioneAcquirente", "M&C AUTO S.N.C."),
            Map.of("denominazioneVenditore", "MANUALE", "denominazioneAcquirente", "MANUALE"), Map.of());

        var result = service.salvaBozza(78L, request);

        assertEquals(2L, result.versione());
        JsonNode fields = mapper.readTree(entity.getAnteprimaJson()).path("compilazioneManuale").path("campi");
        assertEquals("Mario Rossi", fields.path("denominazioneVenditore").path("valore").asText());
        assertEquals("M&C AUTO S.N.C.", fields.path("denominazioneAcquirente").path("valore").asText());
    }

    @Test
    void bozzaConsenteConfermaEsplicitaSoloDiUnCandidatoOcrEsistente() throws Exception {
        ImportazioneDocumentale entity = revisione(79L);
        ObjectNode root = (ObjectNode) mapper.readTree(entity.getAnteprimaJson());
        ObjectNode evidence = root.path("campiDocumento").deepCopy();
        ObjectNode byField = evidence.putObject("campiConEvidenza");
        ObjectNode price = byField.putObject("prezzo");
        price.putArray("candidati").addObject().put("valore", "650.00");
        root.set("campiDocumento", evidence);
        entity.setAnteprimaJson(root.toString());
        when(importazioni.findByIdForUpdate(79L)).thenReturn(Optional.of(entity));
        when(importazioni.save(entity)).thenReturn(entity);

        service.salvaBozza(79L, new CompilazioneManualeBozzaRequest(1L,
            Map.of("prezzo", "650.00"), Map.of("prezzo", "OCR_CONFERMATO"), Map.of()));

        JsonNode saved = mapper.readTree(entity.getAnteprimaJson()).path("compilazioneManuale")
            .path("campi").path("prezzo");
        assertEquals("OCR_CONFERMATO", saved.path("origine").asText());
        assertEquals("650.00", saved.path("valore").asText());
    }

    @Test
    void confermaAvvisaDuplicatiEQuadraturaSenzaBloccareECollegaAutoInventario() throws Exception {
        ImportazioneDocumentale entity = revisione(80L);
        entity.setAnteprimaJson(previewWithDraftAndPayments());
        when(importazioni.findByIdForUpdate(80L)).thenReturn(Optional.of(entity));
        DocumentoAmministrativo existing = new DocumentoAmministrativo();
        existing.setId(880L);
        existing.setDatiEstratti(snapshotExistingAct());
        when(documenti.findAllByDatiEstrattiContaining(anyString())).thenReturn(List.of(existing));
        Auto inventory = new Auto();
        inventory.setId(44L);
        inventory.setTarga("AB123CD");
        when(auto.findByTargaIgnoreCase("AB123CD")).thenReturn(Optional.of(inventory));
        AtomicReference<DocumentoAmministrativo> savedDocument = new AtomicReference<>();
        when(documenti.saveAndFlush(any())).thenAnswer(invocation -> {
            DocumentoAmministrativo doc = invocation.getArgument(0);
            doc.setId(902L);
            savedDocument.set(doc);
            return doc;
        });
        when(allegati.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(importazioni.save(entity)).thenReturn(entity);

        var created = service.conferma(80L, new CompilazioneManualeConfermaRequest(1L));

        JsonNode snapshot = mapper.readTree(savedDocument.get().getDatiEstratti()).path("confermaManuale");
        assertEquals(3, snapshot.path("avvisi").size());
        assertEquals(3, created.avvisi().size());
        assertTrue(created.duplicato());
        assertFalse(created.idempotente());
        assertEquals("NON_COERENTE", snapshot.path("quadraturaImportiVersati").path("stato").asText());
        assertEquals(44L, snapshot.path("veicoloInventario").path("autoId").asLong());
        assertEquals("INVENTARIO", snapshot.path("veicoloInventario").path("origine").asText());
        // Il collegamento veicolo resta nello snapshot, senza colonna dedicata nel database.
        assertEquals(44L, snapshot.path("veicoloInventario").path("autoId").asLong());
        assertEquals(902L, created.documentoId());
    }

    @Test
    void acquisizioneRifiutaPdfConEstensioneMaFirmaNonValida() {
        MockMultipartFile file = new MockMultipartFile("file", "not-a-pdf.pdf", "application/pdf",
            "NOT PDF".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> service.acquisisci(file));
        assertEquals(400, ex.getStatusCode().value());
        verifyNoInteractions(importazioni, storage);
    }

    @Test
    void originaleXmlRestaDisponibileInRevisioneConContentTypeSicuro() throws Exception {
        ImportazioneDocumentale entity = revisione(82L);
        entity.setNomeOriginale("fattura-sintetica.xml");
        entity.setTipoContenuto("application/xml");
        when(importazioni.findById(82L)).thenReturn(Optional.of(entity));
        when(storage.leggi(entity.getPercorsoStorage())).thenReturn("<FatturaElettronica/>".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        var original = service.originale(82L);

        assertEquals("application/xml", original.tipoContenuto());
        assertEquals("fattura-sintetica.xml", original.nomeOriginale());
        assertTrue(new String(original.contenuto(), java.nio.charset.StandardCharsets.UTF_8).contains("FatturaElettronica"));
    }

    @Test
    void originaleNonDisponibileDopoConferma() {
        ImportazioneDocumentale entity = revisione(77L);
        entity.setStato(ImportazioneDocumentale.Stato.REGISTRATA);
        entity.setPercorsoStorage(null);
        when(importazioni.findById(77L)).thenReturn(Optional.of(entity));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> service.originale(77L));
        assertEquals(409, ex.getStatusCode().value());
    }

    private ImportazioneDocumentale revisione(Long id) {
        ImportazioneDocumentale entity = new ImportazioneDocumentale();
        entity.setId(id);
        entity.setNomeOriginale("atto-sintetico.pdf");
        entity.setTipoContenuto("application/pdf");
        entity.setDimensioneBytes(128);
        entity.setSha256("a".repeat(64));
        entity.setPercorsoStorage("r2:amministrazione/test/originale.pdf");
        entity.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
        entity.setAnteprimaJson(emptyPreview());
        return entity;
    }

    private String emptyPreview() {
        ObjectNode root = mapper.createObjectNode();
        root.put("formato", "PDF_ATTO_ACQUISTO_MANUALE");
        root.put("metodoEstrazione", "MANUALE_NON_ESEGUITO");
        root.put("tipoSuggerito", "ATTO_ACQUISTO");
        root.putObject("campiDocumento");
        root.putObject("veicolo");
        ObjectNode draft = root.putObject("compilazioneManuale");
        draft.put("versione", 1);
        draft.put("stato", "BOZZA");
        draft.putObject("campi");
        return root.toString();
    }

    private String previewWithDraftAndPayments() {
        ObjectNode root = mapper.createObjectNode();
        root.put("formato", "PDF_ATTO_ACQUISTO_MANUALE");
        root.putObject("campiDocumento");
        root.putObject("veicolo");
        ObjectNode draft = root.putObject("compilazioneManuale");
        draft.put("versione", 1);
        draft.put("stato", "BOZZA");
        ObjectNode fields = draft.putObject("campi");
        field(fields, "targa", "AB123CD");
        field(fields, "dataAtto", "2026-06-17");
        field(fields, "prezzo", "650.00");
        field(fields, "regimeIvaAtto", "MARGINE_GLOBALE");
        field(fields, "riferimentoPratica", "7889/2026");
        field(fields, "qualitaVenditore", "PRIVATO");
        field(fields, "denominazioneVenditore", "Mario Rossi");
        field(fields, "denominazioneAcquirente", "M&C AUTO S.N.C.");
        ObjectNode payments = fields.putObject("importiVersati");
        payments.put("valore", mapper.createObjectNode().put("emolumenti", "13.50")
            .put("bollo", "32.00").put("totale", "46.00"));
        payments.put("origine", "MANUALE");
        payments.put("evidenza", "Importi trascritti dalla sezione versamenti del modulo");
        return root.toString();
    }

    private String snapshotExistingAct() {
        ObjectNode root = mapper.createObjectNode();
        ObjectNode manual = root.putObject("confermaManuale");
        ObjectNode fields = manual.putObject("campiFinali");
        field(fields, "targa", "AB123CD");
        field(fields, "riferimentoPratica", "7889/2026");
        return root.toString();
    }

    private String previewWithDraft() {
        ObjectNode root = mapper.createObjectNode();
        root.put("formato", "PDF_ATTO_ACQUISTO_MANUALE");
        root.put("metodoEstrazione", "MANUALE_NON_ESEGUITO");
        root.putObject("campiDocumento");
        root.putObject("veicolo");
        ObjectNode draft = root.putObject("compilazioneManuale");
        draft.put("versione", 1);
        draft.put("stato", "BOZZA");
        ObjectNode fields = draft.putObject("campi");
        field(fields, "targa", "AB123CD");
        field(fields, "dataAtto", "2026-06-17");
        field(fields, "prezzo", "650.00");
        field(fields, "regimeIvaAtto", "MARGINE_GLOBALE");
        field(fields, "riferimentoPratica", "7889/2026");
        field(fields, "qualitaVenditore", "PRIVATO");
        field(fields, "denominazioneVenditore", "Mario Rossi");
        field(fields, "denominazioneAcquirente", "M&C AUTO S.N.C.");
        return root.toString();
    }

    @Test
    void creaConfermaEReplayAttoManualeSenzaPdfSenzaInvocareStorage() throws Exception {
        when(importazioni.saveAndFlush(any())).thenAnswer(invocation -> {
            ImportazioneDocumentale entity = invocation.getArgument(0);
            entity.setId(83L);
            return entity;
        });
        var createdDraft = service.creaBozzaSenzaPdf();
        assertEquals(83L, createdDraft.importazioneId());
        ImportazioneDocumentale entity = new ImportazioneDocumentale();
        entity.setId(83L);
        entity.setNomeOriginale("Atto manuale senza allegato");
        entity.setTipoContenuto("application/x-vecto-manual");
        entity.setDimensioneBytes(0);
        entity.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
        entity.setAnteprimaJson(emptyPreview());
        when(importazioni.findByIdForUpdate(83L)).thenReturn(Optional.of(entity));
        when(importazioni.save(entity)).thenReturn(entity);
        when(documenti.findAllByDatiEstrattiContaining(anyString())).thenReturn(List.of());
        when(auto.findByTargaIgnoreCase("AB123CD")).thenReturn(Optional.empty());
        AtomicReference<DocumentoAmministrativo> persisted = new AtomicReference<>();
        when(documenti.saveAndFlush(any())).thenAnswer(invocation -> {
            DocumentoAmministrativo doc = invocation.getArgument(0);
            doc.setId(903L);
            persisted.set(doc);
            return doc;
        });
        var values = Map.<String, Object>of(
            "targa", "AB123CD", "dataAtto", "2026-06-17", "prezzo", "650.00",
            "regimeIvaAtto", "DA_VERIFICARE", "riferimentoPratica", "7889/2026",
            "qualitaVenditore", "PRIVATO", "denominazioneVenditore", "Mario Rossi",
            "denominazioneAcquirente", "M&C AUTO S.N.C.");
        service.salvaBozza(83L, new CompilazioneManualeBozzaRequest(1L, values, Map.of(), Map.of()));
        var confirmed = service.conferma(83L, new CompilazioneManualeConfermaRequest(2L));
        assertEquals(903L, confirmed.documentoId());
        assertFalse(confirmed.duplicato());
        assertFalse(confirmed.idempotente());
        assertEquals(ImportazioneDocumentale.Stato.REGISTRATA, entity.getStato());
        assertNull(entity.getPercorsoStorage());
        verify(allegati, never()).save(any());
        verifyNoInteractions(storage);
        var replay = service.conferma(83L, new CompilazioneManualeConfermaRequest(999L));
        assertEquals(confirmed.documentoId(), replay.documentoId());
        assertFalse(replay.duplicato());
        assertTrue(replay.idempotente());
        verify(documenti, times(1)).saveAndFlush(any());
    }

    private ImportazioneDocumentale manualeSenzaPdf(Long id) {
        ImportazioneDocumentale entity = new ImportazioneDocumentale();
        entity.setId(id);
        entity.setNomeOriginale("Atto manuale senza allegato");
        entity.setTipoContenuto("application/x-vecto-manual");
        entity.setDimensioneBytes(0);
        entity.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
        entity.setAnteprimaJson(emptyPreview());
        return entity;
    }

    private void field(ObjectNode fields, String name, String value) {
        ObjectNode field = fields.putObject(name);
        field.put("valore", value);
        field.put("origine", "MANUALE");
        field.putNull("evidenza");
    }

    private MockMultipartFile pdf(String name) {
        return new MockMultipartFile("file", name, "application/pdf",
            "%PDF-1.4\n% synthetic fixture only\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }
}
