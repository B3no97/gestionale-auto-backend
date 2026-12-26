package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.simulazione.MargineGlobaleSimulator;
import com.example.gestionale_auto.repository.AutoRepository;
import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest;
import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest.RigaRevisioneIvaRequest;
import com.example.gestionale_auto.iva.dto.RevisioneIvaMassivaRequest;
import com.example.gestionale_auto.iva.model.StatoLiquidazioneMargineGlobale;
import com.example.gestionale_auto.iva.model.StatoLiquidazionePeriodicaIva;
import com.example.gestionale_auto.iva.repository.LiquidazioneMargineGlobaleRepository;
import com.example.gestionale_auto.iva.repository.LiquidazionePeriodicaIvaRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RevisioneIvaServiceTest {
    private static final LocalDate DAL = LocalDate.of(2026, 10, 1);
    private static final LocalDate AL = LocalDate.of(2026, 12, 31);

    private RevisioneIvaService service(DocumentoAmministrativoRepository documents,
            LiquidazionePeriodicaIvaRepository vatPeriods, LiquidazioneMargineGlobaleRepository marginPeriods) {
        AutoRepository autoRepository = mock(AutoRepository.class);
        when(autoRepository.existsById(anyLong())).thenReturn(true);
        return new RevisioneIvaService(documents, vatPeriods, marginPeriods,
            new ObjectMapper(), mock(MargineGlobaleSimulator.class), autoRepository);
    }

    private RevisioneIvaService service(DocumentoAmministrativoRepository documents,
            LiquidazionePeriodicaIvaRepository vatPeriods, LiquidazioneMargineGlobaleRepository marginPeriods,
            MargineGlobaleSimulator simulator) {
        AutoRepository autoRepository = mock(AutoRepository.class);
        when(autoRepository.existsById(anyLong())).thenReturn(true);
        return new RevisioneIvaService(documents, vatPeriods, marginPeriods, new ObjectMapper(), simulator, autoRepository);
    }

    private DocumentoAmministrativo document() {
        DocumentoAmministrativo d = new DocumentoAmministrativo();
        d.setId(41L);
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        d.setDataDocumento(LocalDate.of(2026, 10, 15));
        d.setNumeroDocumento("FT-41");
        d.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00",
             "imposta":"22.00","esigibilitaIva":"I","riferimentoNormativo":null,
             "speseAccessorie":"0.00","arrotondamento":"0.00"}]}
            """);
        d.setImponibile(new BigDecimal("100.00"));
        d.setImposta(new BigDecimal("22.00"));
        d.setTotale(new BigDecimal("122.00"));
        return d;
    }

    private RevisioneIvaDocumentoRequest venditaOrdinaria() {
        return new RevisioneIvaDocumentoRequest("VENDITA", "Vendita ordinaria: veicolo non ammissibile al regime margine secondo documentazione", List.of(
            new RigaRevisioneIvaRequest(1, "ORDINARIO", new BigDecimal("100.00"),
                new BigDecimal("22.00"), null, null, "VENDITA_ORDINARIA",
                false, null, null, null, null)));
    }

    private void periodoAperto(LiquidazionePeriodicaIvaRepository vat, LiquidazioneMargineGlobaleRepository margin) {
        when(vat.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
            eq(StatoLiquidazionePeriodicaIva.CONFERMATA), any(), any())).thenReturn(false);
        when(margin.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
            eq(StatoLiquidazioneMargineGlobale.CONFERMATA), any(), any())).thenReturn(false);
    }

    @Test
    void elencoRianalizzaDocumentiConRigheIvaManualiSenzaRiepiloghiXml() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
             "origineRiepiloghiIva":"INSERIMENTO_MANUALE",
             "riepiloghiIvaManuali":[{"numeroRiga":1,"aliquotaIva":"22.00","natura":null,
               "imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I","origine":"INSERIMENTO_MANUALE"}]}
            """);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(d), PageRequest.of(0, 5), 1));

        Map<String, Object> result = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class))
            .elenco(DAL, AL);

        assertEquals(1, result.get("totaleDocumenti"));
        Map<?, ?> item = (Map<?, ?>) ((List<?>) result.get("documenti")).get(0);
        assertEquals(1, ((List<?>) item.get("righe")).size());
        assertEquals(new BigDecimal("22.00"), ((Map<?, ?>) ((List<?>) item.get("righe")).get(0)).get("impostaAttesa"));
    }

    @Test
    void dettaglioConservaValoriXmlCalcoloAttesoSpeseEArrotondamento() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[
               {"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"},
               {"aliquotaIva":"0.00","natura":"N4","imponibile":"20.00","imposta":"0.00","speseAccessorie":"2.50","arrotondamento":"0.01","riferimentoNormativo":"art. 10"},
               {"aliquotaIva":"0.00","natura":"N6.7","imponibile":"10.00","imposta":"0.00"},
               {"aliquotaIva":"10.00","natura":null,"imponibile":"50.00","imposta":"5.00"},
               {"aliquotaIva":"0.00","natura":"N3.1","imponibile":"30.00","imposta":"0.00"},
               {"aliquotaIva":"0.00","natura":"N5","imponibile":"200.00","imposta":"0.00"}
             ]}
            """);
        when(documents.findById(41L)).thenReturn(Optional.of(d));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));

        var result = service.dettaglio(41L);
        List<?> rows = (List<?>) result.get("righe");
        assertEquals(6, rows.size());
        Map<?, ?> first = (Map<?, ?>) rows.get(0);
        Map<?, ?> second = (Map<?, ?>) rows.get(1);
        Map<?, ?> third = (Map<?, ?>) rows.get(2);
        Map<?, ?> fourth = (Map<?, ?>) rows.get(3);
        Map<?, ?> fifth = (Map<?, ?>) rows.get(4);
        Map<?, ?> sixth = (Map<?, ?>) rows.get(5);
        assertEquals(22.00, ((Number) first.get("impostaAttesa")).doubleValue(), 0.001);
        assertEquals("SCELTA_SIMONE_OBBLIGATORIA", second.get("classificazioneSuggerita"));
        assertEquals(2.50, ((Number) second.get("speseAccessorieXml")).doubleValue(), 0.001);
        assertEquals(0.01, ((Number) second.get("arrotondamentoXml")).doubleValue(), 0.001);
        assertEquals("art. 10", second.get("riferimentoNormativo"));
        assertEquals("SCELTA_SIMONE_OBBLIGATORIA", third.get("classificazioneSuggerita"));
        assertEquals(5.00, ((Number) fourth.get("impostaAttesa")).doubleValue(), 0.001);
        assertEquals("SCELTA_SIMONE_OBBLIGATORIA", fifth.get("classificazioneSuggerita"));
        assertEquals("N5_MARGINE_DA_VERIFICARE", sixth.get("classificazioneSuggerita"));
        assertEquals("SCELTA_SIMONE_OBBLIGATORIA", first.get("classificazioneSuggerita"));
    }

    @Test
    void confermaSalvaSoloRevisioneStagingEAuditNelloSnapshot() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vatPeriods, marginPeriods);
        when(documents.save(any())).thenAnswer(invocation -> (DocumentoAmministrativo) invocation.getArgument(0));

        service(documents, vatPeriods, marginPeriods).conferma(41L, venditaOrdinaria());

        JsonNode saved = new ObjectMapper().readTree(d.getDatiEstratti());
        assertEquals("CONFERMATA_STAGING", saved.path("revisioneIva").path("stato").asText());
        assertEquals(1, saved.path("auditRevisioneIva").size());
        assertTrue(saved.path("revisioneIva").path("righe").get(0).has("xmlOriginale"));
        verify(documents, times(1)).save(d);
        verify(vatPeriods, never()).save(any());
        verify(marginPeriods, never()).save(any());
    }

    @Test
    void rettificaRichiedeMotivoEConservaPrimaEDopo() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vatPeriods, marginPeriods);
        when(documents.save(any())).thenAnswer(invocation -> (DocumentoAmministrativo) invocation.getArgument(0));
        RevisioneIvaService service = service(documents, vatPeriods, marginPeriods);

        RevisioneIvaDocumentoRequest iniziale = venditaOrdinaria();
        service.conferma(41L, iniziale);
        assertThrows(ResponseStatusException.class, () -> service.conferma(41L,
            new RevisioneIvaDocumentoRequest("VENDITA", null, iniziale.righe())));
        service.conferma(41L, new RevisioneIvaDocumentoRequest("VENDITA", "rettifica aliquota verificata",
            List.of(new RigaRevisioneIvaRequest(1, "ORDINARIO", new BigDecimal("100.00"),
                new BigDecimal("22.00"), null, null, "VENDITA_ORDINARIA",
                false, null, null, null, null))));

        JsonNode saved = new ObjectMapper().readTree(d.getDatiEstratti());
        assertEquals(2, saved.path("auditRevisioneIva").size());
        assertTrue(saved.path("auditRevisioneIva").get(1).has("prima"));
        assertTrue(saved.path("auditRevisioneIva").get(1).has("dopo"));
    }

    @Test
    void acquistoOrdinarioSenzaDetraibilitaVieneBloccato() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vatPeriods, marginPeriods);

        var request = new RevisioneIvaDocumentoRequest("ACQUISTO", null, List.of(
            new RigaRevisioneIvaRequest(1, "ORDINARIO", new BigDecimal("100.00"),
                new BigDecimal("22.00"), null, null, "SPESA_DETRAIBILE",
                false, null, null, null, null)));

        assertThrows(ResponseStatusException.class, () -> service(documents, vatPeriods, marginPeriods).conferma(41L, request));
        verify(documents, never()).save(any());
    }

    @Test
    void differenzaIvaOltreDueCentesimiBloccaLaConferma() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti("""
            {"riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.03"}]}
            """);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vatPeriods, marginPeriods);
        var request = new RevisioneIvaDocumentoRequest("VENDITA", null, List.of(
            new RigaRevisioneIvaRequest(1, "ORDINARIO", new BigDecimal("100.00"),
                new BigDecimal("22.03"), null, null, "VENDITA_ORDINARIA",
                false, null, null, null, null)));

        assertThrows(ResponseStatusException.class, () -> service(documents, vatPeriods, marginPeriods).conferma(41L, request));
        verify(documents, never()).save(any());
    }

    @Test
    void reverseChargeRichiedeAliquotaEPercentualeEsplicite() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti("""
            {"riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N6.7","imponibile":"100.00","imposta":"0.00"}]}
            """);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vatPeriods, marginPeriods);
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var request = new RevisioneIvaDocumentoRequest("ACQUISTO", "Reverse charge verificato su documento e controparte", List.of(
            new RigaRevisioneIvaRequest(1, "REVERSE_CHARGE", new BigDecimal("100.00"),
                new BigDecimal("22.00"), new BigDecimal("100"), new BigDecimal("22"),
                "REVERSE_CHARGE", false, null, null, null, null)));

        service(documents, vatPeriods, marginPeriods).conferma(41L, request);

        JsonNode saved = new ObjectMapper().readTree(d.getDatiEstratti());
        assertEquals(22.00, saved.path("revisioneIva").path("righe").get(0).path("impostaAttesa").asDouble(), 0.001);
    }

    @Test
    void acquistoIntraUeTd18RichiedeReverseChargeEsplicitoEBloccaMargine() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO","tipoDocumento":"TD18"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}]}
            """);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vatPeriods, marginPeriods);
        var margin = new RevisioneIvaDocumentoRequest("ACQUISTO", "Tentativo di margine su TD18", List.of(
            new RigaRevisioneIvaRequest(1, "REGIME_MARGINE", new BigDecimal("100.00"), BigDecimal.ZERO,
                BigDecimal.ZERO, null, "ACQUISTO_VEICOLO_MARGINE", true, null, "41",
                new BigDecimal("22"), null)));
        assertThrows(ResponseStatusException.class, () -> service(documents, vatPeriods, marginPeriods).conferma(41L, margin));
        verify(documents, never()).save(any());
    }

    @Test
    void acquistoN4PuoEntrareNelMargineSoloConArt10VentisetteQuinquiesDocumentato() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO","tipoDocumento":"TD01"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N4","imponibile":"100.00","imposta":"0.00",
             "esigibilitaIva":"I","riferimentoNormativo":"art. 10, n. 27-quinquies, DPR 633/72"}]}
            """);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vatPeriods, marginPeriods);
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var request = new RevisioneIvaDocumentoRequest("ACQUISTO",
            "Verificata esenzione ex art. 10 n. 27-quinquies e presupposto di non detrazione a monte", List.of(
                new RigaRevisioneIvaRequest(1, "REGIME_MARGINE", new BigDecimal("100.00"), BigDecimal.ZERO,
                    BigDecimal.ZERO, null, "ACQUISTO_VEICOLO_MARGINE", true, null, "41",
                    new BigDecimal("22.00"), null)));

        service(documents, vatPeriods, marginPeriods).conferma(41L, request);

        JsonNode saved = new ObjectMapper().readTree(d.getDatiEstratti());
        assertEquals("REGIME_MARGINE", saved.path("revisioneIva").path("righe").get(0).path("trattamento").asText());
        verify(documents).save(d);
    }

    @Test
    void acquistoN4PuòUsareRiferimentoTestoUnico2027Art37LetteraGg() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setDataDocumento(LocalDate.of(2027, 1, 15));
        d.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO","tipoDocumento":"TD01"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N4","imponibile":"100.00","imposta":"0.00",
             "esigibilitaIva":"I","riferimentoNormativo":"art. 37, comma 1, lettera gg), D.Lgs. 10/2026"}]}
            """);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vatPeriods, marginPeriods);
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var request = new RevisioneIvaDocumentoRequest("ACQUISTO",
            "Verificata esenzione ex art. 37, comma 1, lettera gg) del Testo unico IVA 2027", List.of(
                new RigaRevisioneIvaRequest(1, "REGIME_MARGINE", new BigDecimal("100.00"), BigDecimal.ZERO,
                    BigDecimal.ZERO, null, "ACQUISTO_VEICOLO_MARGINE", true, null, "41",
                    new BigDecimal("22.00"), null)));

        service(documents, vatPeriods, marginPeriods).conferma(41L, request);

        JsonNode saved = new ObjectMapper().readTree(d.getDatiEstratti());
        assertEquals("REGIME_MARGINE", saved.path("revisioneIva").path("righe").get(0).path("trattamento").asText());
        verify(documents).save(d);
    }

    @Test
    void reverseChargeSuRiparazioneInMargineGeneraDebitoMaNonCredito() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO","tipoDocumento":"TD17"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N6.7","imponibile":"100.00","imposta":"22.00",
             "esigibilitaIva":"I","riferimentoNormativo":"art. 17, DPR 633/72"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"ACQUISTO","righe":[{
               "numeroRiga":1,"trattamento":"REVERSE_CHARGE","classificazione":"SPESA_RIPARAZIONE_MARGINE",
               "imponibileConfermato":"100.00","impostaConfermata":"22.00","percentualeDetraibilita":"0",
               "aliquotaConfermata":"22","aliquotaMargine":"22","ammessaAlMargine":true,"veicoloId":"41",
               "xmlOriginale":{"aliquotaIva":"0.00","natura":"N6.7","esigibilitaIva":"I"},
               "documentoOrigineId":""}]}}
            """);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(d), PageRequest.of(0, 5), 1));

        Map<String, Object> preview = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class),
            new MargineGlobaleSimulator()).anteprimaAggregata(DAL, AL, BigDecimal.ZERO, BigDecimal.ZERO);

        assertEquals(new BigDecimal("22.00"), preview.get("ivaDebitoOrdinariaEReverse"));
        assertEquals(new BigDecimal("0.00"), preview.get("ivaCreditoDetraibile"));
    }

    @Test
    void esportazioneN31BloccaConfermaFincheNonEsisteRettificaCostoMargine() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA","tipoDocumento":"TD01"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N3.1","imponibile":"100.00","imposta":"0.00",
             "esigibilitaIva":"I","riferimentoNormativo":"art. 8, comma 1, DPR 633/72"}]}
            """);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vatPeriods, marginPeriods);
        var request = new RevisioneIvaDocumentoRequest("VENDITA", "Esportazione da documentare", List.of(
            new RigaRevisioneIvaRequest(1, "NON_IMPONIBILE", new BigDecimal("100.00"), BigDecimal.ZERO,
                null, null, "NON_IMPONIBILE", false, null, null, null, null)));

        assertThrows(ResponseStatusException.class,
            () -> service(documents, vatPeriods, marginPeriods).conferma(41L, request));
        verify(documents, never()).save(any());
    }

    @Test
    void spesaRiparazionePuoRidurreMargineEConservareDetraibilitaSeparata() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vatPeriods, marginPeriods);
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var request = new RevisioneIvaDocumentoRequest("ACQUISTO", "Riparazione inerente al veicolo nel regime margine", List.of(
            new RigaRevisioneIvaRequest(1, "ORDINARIO", new BigDecimal("100.00"),
                new BigDecimal("22.00"), BigDecimal.ZERO, null, "SPESA_RIPARAZIONE_MARGINE",
                true, "RIPARAZIONE", "41", null, null)));

        service(documents, vatPeriods, marginPeriods).conferma(41L, request);

        JsonNode saved = new ObjectMapper().readTree(d.getDatiEstratti());
        JsonNode row = saved.path("revisioneIva").path("righe").get(0);
        assertEquals("ORDINARIO", row.path("trattamento").asText());
        assertEquals("SPESA_RIPARAZIONE_MARGINE", row.path("classificazione").asText());
        assertEquals(0, row.path("percentualeDetraibilita").asInt());
        assertTrue(row.path("ammessaAlMargine").asBoolean());
    }

    @Test
    void spesaDiRiparazioneNelMargineBloccaDetrazioneParziale() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vatPeriods, marginPeriods);
        var request = new RevisioneIvaDocumentoRequest("ACQUISTO", null, List.of(
            new RigaRevisioneIvaRequest(1, "ORDINARIO", new BigDecimal("100.00"),
                new BigDecimal("22.00"), new BigDecimal("50"), null, "SPESA_RIPARAZIONE_MARGINE",
                true, "RIPARAZIONE", "41", null, null)));

        assertThrows(ResponseStatusException.class, () -> service(documents, vatPeriods, marginPeriods).conferma(41L, request));
        verify(documents, never()).save(any());
    }

    @Test
    void periodoChiusoBloccaConferma() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(document()));
        when(vatPeriods.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
            eq(StatoLiquidazionePeriodicaIva.CONFERMATA), any(), any())).thenReturn(true);

        assertThrows(ResponseStatusException.class, () ->
            service(documents, vatPeriods, marginPeriods).conferma(41L, venditaOrdinaria()));
        verify(documents, never()).save(any());
    }

    @Test
    void anteprimaMargineUsaCostoLordoEEscludeIvaCredito() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        MargineGlobaleSimulator simulator = mock(MargineGlobaleSimulator.class);
        DocumentoAmministrativo d = document();
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"ACQUISTO","righe":[
               {"numeroRiga":1,"trattamento":"ORDINARIO","classificazione":"SPESA_RIPARAZIONE_MARGINE",
                "imponibileConfermato":"100.00","impostaConfermata":"22.00","percentualeDetraibilita":"0",
                "ammessaAlMargine":true,"tipoSpesa":"RIPARAZIONE","veicoloId":"41",
                "xmlOriginale":{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I","speseAccessorie":"10.00","arrotondamento":"0.01"}}]}}
            """);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(d), PageRequest.of(0, 5), 1));
        MargineGlobaleSimulator.Risultato noMargin = new MargineGlobaleSimulator.Risultato(false, "ANTEPRIMA_NON_PERSISTENTE",
            2026, 4, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of(), List.of(), List.of(), "test");
        when(simulator.simula(any(MargineGlobaleSimulator.Richiesta.class))).thenReturn(noMargin);

        Map<String, Object> result = service(documents, vatPeriods, marginPeriods, simulator)
            .anteprimaAggregata(DAL, AL, new BigDecimal("0.00"), new BigDecimal("0.00"));

        ArgumentCaptor<MargineGlobaleSimulator.Richiesta> captor = ArgumentCaptor.forClass(MargineGlobaleSimulator.Richiesta.class);
        verify(simulator).simula(captor.capture());
        assertEquals(new BigDecimal("122.00"), captor.getValue().movimenti().get(0).importoLordo());
        assertEquals(new BigDecimal("0.00"), result.get("ivaCreditoDetraibile"));
    }

    @Test
    void scansioneDi50DocumentiUsaPagineDa5SenzaCaricareTuttoInUnBlocco() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        List<DocumentoAmministrativo> all = new java.util.ArrayList<>();
        for (long id = 100; id < 150; id++) {
            DocumentoAmministrativo d = document();
            d.setId(id);
            d.setNumeroDocumento("FT-" + id);
            d.setDatiEstratti("""
                {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
                 "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}]}
                """);
            all.add(d);
        }
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class))).thenAnswer(invocation -> {
                Pageable pageable = invocation.getArgument(2);
                int start = (int) pageable.getOffset();
                int end = Math.min(start + pageable.getPageSize(), all.size());
                return new PageImpl<>(all.subList(start, end), pageable, all.size());
            });

        Map<String, Object> result = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class))
            .elenco(DAL, AL);

        assertEquals(50, result.get("totaleDocumenti"));
        assertEquals(50, ((List<?>) result.get("documenti")).size());
        verify(documents, times(10)).findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class));
    }

    @Test
    void confermaMassivaLimitaOgniBloccoA5Documenti() {
        RevisioneIvaService service = service(mock(DocumentoAmministrativoRepository.class),
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));
        assertThrows(ResponseStatusException.class, () -> service.confermaMassiva(
            new RevisioneIvaMassivaRequest(DAL, AL, List.of(1L, 2L, 3L, 4L, 5L, 6L))));
    }

    @Test
    void prevalidaN5RichiedeVeicoloAliquotaMotivoEAuditSenzaConfermareFattura() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA","tipoDocumento":"TD01"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N5","imponibile":"122.00","imposta":"0.00","esigibilitaIva":"I"}]}
            """);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Map<String, Object> result = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class))
            .prevalidaN5(41L, new com.example.gestionale_auto.iva.dto.PrevalidazioneMargineN5Request(
                "41", new BigDecimal("22.00"), "Fattura N5 e provenienza veicolo controllate"));

        JsonNode saved = new ObjectMapper().readTree(d.getDatiEstratti());
        assertEquals(true, result.get("prevalidata"));
        assertEquals("41", saved.path("prevalidazioneMargineN5").path("veicoloId").asText());
        assertEquals(1, saved.path("auditRevisioneIva").size());
        assertTrue(saved.path("revisioneIva").isMissingNode());
        verify(documents).save(d);
    }

    @Test
    void prevalidaN5BloccaSeTipoDocumentoXmlNonEIdentificato() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N5","imponibile":"122.00","imposta":"0.00","esigibilitaIva":"I"}]}
            """);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));

        assertThrows(ResponseStatusException.class, () -> service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class))
            .prevalidaN5(41L, new com.example.gestionale_auto.iva.dto.PrevalidazioneMargineN5Request(
                "41", new BigDecimal("22.00"), "Documento e provenienza verificati")));
        verify(documents, never()).save(any());
    }

    @Test
    void confermaMassivaAccettaSoloN5ConVeicoloEAliquotaMargineDocumentati() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA","tipoDocumento":"TD01","veicoloId":"41","aliquotaMargine":"22.00","ammessaAlMargine":true},
             "prevalidazioneMargineN5":{"ammessaAlMargine":true,"veicoloId":"41","aliquotaMargine":"22.00","motivo":"Fattura N5 verificata e collegata al VIN"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N5","imponibile":"122.00",
             "imposta":"0.00","esigibilitaIva":"I"}]}
            """);
        when(documents.findById(41L)).thenReturn(Optional.of(d));
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vatPeriods, marginPeriods);
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Map<String, Object> result = service(documents, vatPeriods, marginPeriods)
            .confermaMassiva(new RevisioneIvaMassivaRequest(DAL, AL, List.of(41L)));

        assertEquals(1, result.get("confermatiStaging"));
        JsonNode saved = new ObjectMapper().readTree(d.getDatiEstratti());
        JsonNode row = saved.path("revisioneIva").path("righe").get(0);
        assertEquals("REGIME_MARGINE", row.path("trattamento").asText());
        assertEquals("VENDITA_VEICOLO_MARGINE", row.path("classificazione").asText());

        Map<String, Object> retry = service(documents, vatPeriods, marginPeriods)
            .confermaMassiva(new RevisioneIvaMassivaRequest(DAL, AL, List.of(41L)));
        assertEquals(0, retry.get("confermatiStaging"));
        assertEquals("GIA_CONFERMATO", ((Map<?, ?>) ((List<?>) retry.get("elementi")).get(0)).get("esito"));
        assertEquals(1, saved.path("auditRevisioneIva").size());
    }

    @Test
    void confermaMassivaBloccaAliquoteOrdinarieEQualsiasiNaturaDiversaDaN5() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        when(documents.findById(41L)).thenReturn(Optional.of(d));
        d.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA","veicoloId":"41","aliquotaMargine":"22"},
             "riepiloghiIva":[{"aliquotaIva":"22","natura":null,"imponibile":"100","imposta":"22","esigibilitaIva":"I"}]}
            """);
        Map<String, Object> result = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class))
            .confermaMassiva(new RevisioneIvaMassivaRequest(DAL, AL, List.of(41L)));
        assertEquals(0, result.get("confermatiStaging"));
        assertEquals(1, result.get("bloccati"));
        verify(documents, never()).save(any());
    }


    @Test
    void aliquoteMultipleSonoRipartiteDalSimulatoreSecondoCorrispettivi() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        MargineGlobaleSimulator simulator = mock(MargineGlobaleSimulator.class);
        DocumentoAmministrativo first = document();
        first.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"0","natura":"N5","imponibile":"100","imposta":"0"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"REGIME_MARGINE","classificazione":"VENDITA_VEICOLO_MARGINE",
                "imponibileConfermato":"100","impostaConfermata":"0","veicoloId":"41","aliquotaMargine":"22",
                "xmlOriginale":{"aliquotaIva":"0","natura":"N5","imponibile":"100","imposta":"0"}}]}}
            """);
        DocumentoAmministrativo second = document();
        second.setId(42L);
        second.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"0","natura":"N5","imponibile":"100","imposta":"0"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"REGIME_MARGINE","classificazione":"VENDITA_VEICOLO_MARGINE",
                "imponibileConfermato":"100","impostaConfermata":"0","veicoloId":"42","aliquotaMargine":"10",
                "xmlOriginale":{"aliquotaIva":"0","natura":"N5","imponibile":"100","imposta":"0"}}]}}
            """);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(first, second), PageRequest.of(0, 5), 2));
        MargineGlobaleSimulator.Risultato noMargin = new MargineGlobaleSimulator.Risultato(false, "ANTEPRIMA_NON_PERSISTENTE",
            2026, 4, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of(), List.of(), List.of(), "test");
        when(simulator.simula(any(MargineGlobaleSimulator.Richiesta.class))).thenReturn(noMargin);

        Map<String, Object> result = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class), simulator)
            .anteprimaAggregata(DAL, AL, BigDecimal.ZERO, BigDecimal.ZERO);

        assertEquals(true, result.get("anteprimaCompleta"));
        assertEquals(new BigDecimal("0.00"), result.get("saldoIvaProposto"));
        assertTrue(((List<?>) result.get("anomalie")).isEmpty());
    }

    @Test
    void notaCreditoRiduceImponibileEImpostaNellAnteprimaAggregata() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        MargineGlobaleSimulator simulator = mock(MargineGlobaleSimulator.class);
        DocumentoAmministrativo sale = document();
        sale.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"ORDINARIO","classificazione":"VENDITA_ORDINARIA",
                "imponibileConfermato":"100.00","impostaConfermata":"22.00","xmlOriginale":
                {"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}}]}}
            """);
        DocumentoAmministrativo credit = document();
        credit.setId(42L);
        credit.setTipo(DocumentoAmministrativo.Tipo.NOTA_CREDITO);
        credit.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"20.00","imposta":"4.40","esigibilitaIva":"I"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"ORDINARIO","classificazione":"VENDITA_ORDINARIA",
                "imponibileConfermato":"20.00","impostaConfermata":"4.40","xmlOriginale":
                {"aliquotaIva":"22.00","natura":null,"imponibile":"20.00","imposta":"4.40","esigibilitaIva":"I"}}]}}
            """);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(sale, credit), PageRequest.of(0, 5), 2));
        MargineGlobaleSimulator.Risultato noMargin = new MargineGlobaleSimulator.Risultato(false, "ANTEPRIMA_NON_PERSISTENTE",
            2026, 4, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of(), List.of(), List.of(), "test");
        when(simulator.simula(any(MargineGlobaleSimulator.Richiesta.class))).thenReturn(noMargin);

        Map<String, Object> result = service(documents, vatPeriods, marginPeriods, simulator)
            .anteprimaAggregata(DAL, AL, new BigDecimal("0.00"), new BigDecimal("0.00"));

        assertEquals(new BigDecimal("17.60"), result.get("ivaDebitoOrdinariaEReverse"));
        assertEquals(new BigDecimal("17.60"), result.get("saldoIvaProposto"));
        assertEquals(2, result.get("documentiConfermati"));
    }

    @Test
    void notaDebitoAumentaImponibileEImpostaNellAnteprimaAggregata() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        MargineGlobaleSimulator simulator = mock(MargineGlobaleSimulator.class);
        DocumentoAmministrativo sale = document();
        sale.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"ORDINARIO","classificazione":"VENDITA_ORDINARIA",
                "imponibileConfermato":"100.00","impostaConfermata":"22.00","xmlOriginale":
                {"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}}]}}
            """);
        DocumentoAmministrativo debit = document();
        debit.setId(42L);
        debit.setTipo(DocumentoAmministrativo.Tipo.NOTA_DEBITO);
        debit.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"20.00","imposta":"4.40","esigibilitaIva":"I"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"ORDINARIO","classificazione":"VENDITA_ORDINARIA",
                "imponibileConfermato":"20.00","impostaConfermata":"4.40","xmlOriginale":
                {"aliquotaIva":"22.00","natura":null,"imponibile":"20.00","imposta":"4.40","esigibilitaIva":"I"}}]}}
            """);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(sale, debit), PageRequest.of(0, 5), 2));
        MargineGlobaleSimulator.Risultato noMargin = new MargineGlobaleSimulator.Risultato(false, "ANTEPRIMA_NON_PERSISTENTE",
            2026, 4, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of(), List.of(), List.of(), "test");
        when(simulator.simula(any(MargineGlobaleSimulator.Richiesta.class))).thenReturn(noMargin);

        Map<String, Object> result = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class), simulator)
            .anteprimaAggregata(DAL, AL, BigDecimal.ZERO, BigDecimal.ZERO);

        assertEquals(new BigDecimal("26.40"), result.get("ivaDebitoOrdinariaEReverse"));
        assertEquals(new BigDecimal("26.40"), result.get("saldoIvaProposto"));
    }

    @Test
    void anteprimaAggregataEsponeXmlDaConfermareMaNonProponeSaldoParziale() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        MargineGlobaleSimulator simulator = mock(MargineGlobaleSimulator.class);
        DocumentoAmministrativo confirmed = document();
        confirmed.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"D"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"ORDINARIO","classificazione":"VENDITA_ORDINARIA",
                "imponibileConfermato":"100.00","impostaConfermata":"22.00","xmlOriginale":
                {"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"D"}}]}}
            """);
        DocumentoAmministrativo pending = document();
        pending.setId(42L);
        pending.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},"riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"50.00","imposta":"11.00","esigibilitaIva":"I"}]}
            """);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(confirmed, pending), PageRequest.of(0, 5), 2));
        MargineGlobaleSimulator.Risultato noMargin = new MargineGlobaleSimulator.Risultato(false, "ANTEPRIMA_NON_PERSISTENTE",
            2026, 4, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of(), List.of(), List.of(), "test");
        when(simulator.simula(any(MargineGlobaleSimulator.Richiesta.class))).thenReturn(noMargin);

        Map<String, Object> result = service(documents, vatPeriods, marginPeriods, simulator)
            .anteprimaAggregata(DAL, AL, new BigDecimal("0.00"), new BigDecimal("0.00"));

        assertEquals(2, result.get("documentiAnalizzati"));
        assertEquals(1, result.get("documentiConfermati"));
        assertEquals(1, result.get("documentiDaConfermare"));
        assertNull(result.get("saldoIvaProposto"));
        assertEquals(false, result.get("anteprimaCompleta"));
        assertEquals(new BigDecimal("22.00"), result.get("ivaDebitoOrdinariaEReverse"));
        assertEquals(2, ((List<?>) result.get("gruppiIva")).size());
        assertEquals(1, ((List<?>) result.get("anomalie")).size());
        verify(simulator).simula(any(MargineGlobaleSimulator.Richiesta.class));
    }

    @Test
    void filtriQ3Q4ERevisioneAnnualeRispettanoGliIntervalliSolari() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            any(LocalDate.class), any(LocalDate.class), any(Pageable.class)))
            .thenAnswer(invocation -> new PageImpl<>(List.of(), invocation.getArgument(2), 0));
        MargineGlobaleSimulator simulator = mock(MargineGlobaleSimulator.class);
        MargineGlobaleSimulator.Risultato empty = new MargineGlobaleSimulator.Risultato(false,
            "ANTEPRIMA_NON_PERSISTENTE", 2026, 3, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of(),
            List.of(), List.of(), "test");
        when(simulator.simula(any(MargineGlobaleSimulator.Richiesta.class))).thenReturn(empty);
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class), simulator);

        LocalDate q3Dal = LocalDate.of(2026, 7, 1), q3Al = LocalDate.of(2026, 9, 30);
        LocalDate q4Dal = LocalDate.of(2026, 10, 1), q4Al = LocalDate.of(2026, 12, 31);
        service.elenco(q3Dal, q3Al);
        service.elenco(q4Dal, q4Al);
        Map<String, Object> q3 = service.anteprimaAggregata(q3Dal, q3Al, BigDecimal.ZERO, BigDecimal.ZERO);
        Map<String, Object> q4 = service.anteprimaAggregata(q4Dal, q4Al, BigDecimal.ZERO, BigDecimal.ZERO);
        Map<String, Object> annual = service.elenco(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));

        assertEquals(0, annual.get("totaleDocumenti"));
        assertEquals(0, q3.get("documentiAnalizzati"));
        assertEquals(0, q4.get("documentiAnalizzati"));
        ResponseStatusException error = assertThrows(ResponseStatusException.class, () ->
            service.anteprimaAggregata(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31),
                BigDecimal.ZERO, BigDecimal.ZERO));
        assertTrue(error.getReason().contains("revisione annuale è solo informativa"));
        verify(documents, times(5)).findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            any(LocalDate.class), any(LocalDate.class), any(Pageable.class));
    }

    @Test
    void rianalisiRecuperaTuttiIRiepiloghiMancantiUnaVoltaSola() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti("""
            {"riepiloghiIva":[{"aliquotaIva":"22.00","imponibile":"100.00","imposta":"22.00"}],
             "campiDocumento":{"datiBeniServiziCompleti":{"DatiRiepilogo":[
              {"AliquotaIVA":"22.00","ImponibileImporto":"100.00","Imposta":"22.00","EsigibilitaIVA":"I"},
              {"AliquotaIVA":"0.00","Natura":"N5","ImponibileImporto":"50.00","Imposta":"0.00","EsigibilitaIVA":"I","RiferimentoNormativo":"Regime del margine"}
            ]}}}
            """);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(d), PageRequest.of(0, 25), 1));
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));

        Map<String, Object> first = service.rianalizzaSnapshot(DAL, AL);
        JsonNode recovered = new ObjectMapper().readTree(d.getDatiEstratti()).path("riepiloghiIva");
        assertEquals(2, recovered.size());
        assertEquals("N5", recovered.get(1).path("natura").asText());
        assertEquals("Regime del margine", recovered.get(1).path("riferimentoNormativo").asText());
        assertEquals(1, first.get("riepiloghiRecuperati"));

        Map<String, Object> second = service.rianalizzaSnapshot(DAL, AL);
        assertEquals(1, second.get("invariati"));
        assertEquals(0, second.get("riepiloghiRecuperati"));
        verify(documents, times(1)).save(d);
    }

    @Test
    void scenariAlternativiIncludonoNonConfermatiSenzaProporreSaldoUfficiale() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        MargineGlobaleSimulator simulator = mock(MargineGlobaleSimulator.class);
        DocumentoAmministrativo purchase = document();
        purchase.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        purchase.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}]}
            """);
        DocumentoAmministrativo sale = document();
        sale.setId(42L);
        sale.setTipo(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        sale.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"300.00","imposta":"66.00","esigibilitaIva":"I"}]}
            """);
        DocumentoAmministrativo n5 = document();
        n5.setId(43L);
        n5.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        n5.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N5","imponibile":"50.00","imposta":"0.00","esigibilitaIva":"I"}]}
            """);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(purchase, sale, n5), PageRequest.of(0, 5), 3));
        MargineGlobaleSimulator.Risultato empty = new MargineGlobaleSimulator.Risultato(false,
            "ANTEPRIMA_NON_PERSISTENTE", 2026, 4, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of(),
            List.of(), List.of(), "test");
        when(simulator.simula(any(MargineGlobaleSimulator.Richiesta.class))).thenReturn(empty);

        Map<String, Object> result = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class), simulator)
            .anteprimaAggregata(DAL, AL, BigDecimal.ZERO, BigDecimal.ZERO);

        assertEquals(3, result.get("documentiAnalizzati"));
        assertEquals(true, ((Map<?, ?>) result.get("quadraturaDocumenti")).get("coerente"));
        assertEquals(0, result.get("documentiConfermati"));
        assertEquals(3, result.get("documentiDaConfermare"));
        assertNull(result.get("saldoIvaProposto"));
        assertEquals(false, result.get("anteprimaCompleta"));
        Map<?, ?> scenarios = (Map<?, ?>) result.get("scenariStimati");
        Map<?, ?> margin = (Map<?, ?>) scenarios.get("margine");
        Map<?, ?> ordinary = (Map<?, ?>) scenarios.get("ordinario");
        assertEquals(new BigDecimal("172.00"), margin.get("acquistiLordi"));
        assertEquals(new BigDecimal("366.00"), margin.get("venditeLorde"));
        assertEquals(new BigDecimal("194.00"), margin.get("margineDopoRiporto"));
        assertEquals(new BigDecimal("34.98"), margin.get("ivaStimataSulMargine"));
        assertEquals(new BigDecimal("66.00"), ordinary.get("ivaDebitoStimata"));
        assertEquals(new BigDecimal("22.00"), ordinary.get("ivaCreditoMassimaStimata"));
        assertEquals(new BigDecimal("44.00"), ordinary.get("saldoStimatoDopoCredito"));
        assertEquals(true, scenarios.get("soloStima"));
        assertEquals(false, scenarios.get("alimentazioneLiquidazione"));
    }

    @Test
    void elencoEscludeDocumentiTestArchiviatiDallaRevisione() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo active = document();
        DocumentoAmministrativo archived = document();
        archived.setId(42L);
        archived.setNumeroDocumento("TEST-IVA-20261226-V1");
        archived.setStato(DocumentoAmministrativo.Stato.ARCHIVIATO);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(active, archived), PageRequest.of(0, 5), 2));

        Map<String, Object> result = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class))
            .elenco(DAL, AL);

        assertEquals(1, result.get("totaleDocumenti"));
        assertEquals(1, ((List<?>) result.get("documenti")).size());
    }


    @Test
    void direzioneFattureAcquistoEVenditaDerivaDalTipoImportatoMaLeNoteRestanoAmbigue() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo purchase = document();
        purchase.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        purchase.setDatiEstratti("""
            {"riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00"}]}
            """);
        DocumentoAmministrativo creditNote = document();
        creditNote.setId(42L);
        creditNote.setTipo(DocumentoAmministrativo.Tipo.NOTA_CREDITO);
        creditNote.setDatiEstratti("""
            {"riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"20.00","imposta":"4.40"}]}
            """);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(purchase, creditNote), PageRequest.of(0, 5), 2));

        Map<String, Object> result = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class))
            .elenco(DAL, AL);
        List<?> items = (List<?>) result.get("documenti");
        assertEquals("ACQUISTO", ((Map<?, ?>) items.get(0)).get("direzioneSuggerita"));
        assertEquals("DA_VERIFICARE", ((Map<?, ?>) items.get(1)).get("direzioneSuggerita"));
    }


    @Test
    void q3ScenariNonVincolantiUsanoLordoMargineEDetraibilitaTeoricaZeroCentopercentoEscludendoN1N4() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        List<DocumentoAmministrativo> items = new java.util.ArrayList<>();
        for (int i = 0; i < 46; i++) {
            BigDecimal taxable = i < 4 ? new BigDecimal("496.64")
                : i < 42 ? new BigDecimal("496.68") : new BigDecimal("496.69");
            BigDecimal expectedTax = taxable.multiply(new BigDecimal("22"))
                .divide(new BigDecimal("100"), 2, java.math.RoundingMode.HALF_UP);
            BigDecimal xmlTax = i < 2 ? expectedTax.subtract(new BigDecimal("0.01")) : expectedTax;
            DocumentoAmministrativo purchase = document();
            purchase.setId(100L + i);
            purchase.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
            purchase.setDataDocumento(LocalDate.of(2026, 7, 15));
            purchase.setDatiEstratti("""
                {"campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
                 "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"%s","imposta":"%s","esigibilitaIva":"I"}]}
                """.formatted(taxable.toPlainString(), xmlTax.toPlainString()));
            items.add(purchase);
        }
        for (int i = 0; i < 2; i++) {
            DocumentoAmministrativo n5 = document();
            n5.setId(50L + i); n5.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
            n5.setDataDocumento(LocalDate.of(2026, 8, 1));
            n5.setDatiEstratti("""
                {"campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
                 "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N5","imponibile":"17195.00","imposta":"0.00","esigibilitaIva":"I"}]}
                """);
            items.add(n5);
        }
        DocumentoAmministrativo n4 = document();
        n4.setId(60L); n4.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        n4.setDataDocumento(LocalDate.of(2026, 8, 2));
        n4.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N4","imponibile":"200.00","imposta":"0.00","esigibilitaIva":"I","riferimentoNormativo":"art. 10"}]}
            """);
        items.add(n4);
        DocumentoAmministrativo n1 = document();
        n1.setId(61L); n1.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        n1.setDataDocumento(LocalDate.of(2026, 8, 3));
        n1.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":"N1","imponibile":"56.50","imposta":"0.00","esigibilitaIva":"I"}]}
            """);
        items.add(n1);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(LocalDate.of(2026, 7, 1)), eq(LocalDate.of(2026, 9, 30)), any(Pageable.class)))
            .thenReturn(new PageImpl<>(items, PageRequest.of(0, 100), items.size()));
        MargineGlobaleSimulator simulator = mock(MargineGlobaleSimulator.class);
        MargineGlobaleSimulator.Risultato empty = new MargineGlobaleSimulator.Risultato(false,
            "ANTEPRIMA_NON_PERSISTENTE", 2026, 3, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of(),
            List.of(), List.of(), "test");
        when(simulator.simula(any(MargineGlobaleSimulator.Richiesta.class))).thenReturn(empty);

        Map<String, Object> result = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class), simulator)
            .anteprimaAggregata(LocalDate.of(2026, 7, 1), LocalDate.of(2026, 9, 30), BigDecimal.ZERO, BigDecimal.ZERO);

        assertEquals(50, result.get("documentiAnalizzati"));
        assertEquals(new BigDecimal("5026.36"), result.get("totaleImpostaXml"));
        assertEquals(new BigDecimal("5038.81"), result.get("totaleImpostaCalcolata"));
        assertEquals(new BigDecimal("-12.45"), result.get("differenzaImpostaXmlCalcolata"));
        List<?> anomalies = (List<?>) result.get("anomalie");
        assertTrue(anomalies.stream().anyMatch(a -> a.toString().contains("Natura N1")));
        Map<?, ?> scenarios = (Map<?, ?>) result.get("scenariStimati");
        Map<?, ?> margin = (Map<?, ?>) scenarios.get("margine");
        Map<?, ?> ordinary = (Map<?, ?>) scenarios.get("ordinario");
        assertEquals(new BigDecimal("62263.52"), margin.get("acquistiLordi"));
        assertEquals(new BigDecimal("5026.38"), ordinary.get("ivaCreditoMassimaStimata"));
        assertEquals(BigDecimal.ZERO.setScale(2), ordinary.get("ivaCreditoStimata0"));
        assertEquals(new BigDecimal("5026.38"), ordinary.get("ivaCreditoStimata100"));
        assertEquals(2, margin.get("righeEscluse"));
        assertEquals(2, ordinary.get("righeEscluse"));
        assertNull(result.get("saldoIvaProposto"));
        assertEquals(false, result.get("anteprimaCompleta"));
    }

    @Test
    void q4VenditaMargineNonSommaLaStessaImpostaComeIvaOrdinaria() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo sale = document();
        sale.setId(77L); sale.setTipo(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        sale.setDataDocumento(LocalDate.of(2026, 11, 12));
        sale.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"156.00","imposta":"34.32","esigibilitaIva":"I"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"ORDINARIO","classificazione":"VENDITA_VEICOLO_MARGINE",
                "imponibileConfermato":"156.00","impostaConfermata":"34.32","ammessaAlMargine":true,
                "veicoloId":"41","aliquotaMargine":"22.00",
                "xmlOriginale":{"aliquotaIva":"22.00","natura":null,"imponibile":"156.00","imposta":"34.32","esigibilitaIva":"I"}}
             ]}}
            """);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(LocalDate.of(2026, 10, 1)), eq(LocalDate.of(2026, 12, 31)), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(sale), PageRequest.of(0, 5), 1));

        Map<String, Object> result = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class),
            new MargineGlobaleSimulator()).anteprimaAggregata(
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31), BigDecimal.ZERO, BigDecimal.ZERO);

        assertEquals(new BigDecimal("0.00"), result.get("ivaDebitoOrdinariaEReverse"));
        Map<?, ?> scenarios = (Map<?, ?>) result.get("scenariStimati");
        Map<?, ?> margin = (Map<?, ?>) scenarios.get("margine");
        Map<?, ?> ordinary = (Map<?, ?>) scenarios.get("ordinario");
        assertEquals(new BigDecimal("34.32"), margin.get("ivaStimataSulMargine"));
        assertEquals(new BigDecimal("0.00"), ordinary.get("ivaDebitoStimata"));
        assertEquals(new BigDecimal("34.32"), margin.get("saldoStimatoDopoCredito"));
        assertEquals(new BigDecimal("0.00"), ordinary.get("saldoStimatoDopoCredito100"));
        assertEquals(new BigDecimal("34.32"), ((MargineGlobaleSimulator.Risultato) result.get("margineGlobale")).ivaSuMargine());
    }

    @Test
    void confermaBloccaN1ConAliquota22EImpostaZero() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":"N1","imponibile":"56.50","imposta":"0.00","esigibilitaIva":"I"}]}
            """);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vatPeriods, marginPeriods);
        var request = new RevisioneIvaDocumentoRequest("ACQUISTO", "Verifica N1", List.of(
            new RigaRevisioneIvaRequest(1, "ESENTE", new BigDecimal("56.50"), BigDecimal.ZERO,
                null, null, "ESENTE", false, null, null, null, null)));
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service(documents, vatPeriods, marginPeriods).conferma(41L, request));
        assertTrue(error.getReason().contains("Natura N1 incoerente"));
        verify(documents, never()).save(any());
    }

}
