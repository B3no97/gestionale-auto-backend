package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.simulazione.MargineGlobaleSimulator;
import com.example.gestionale_auto.repository.AutoRepository;
import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest;
import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest.RigaRevisioneIvaRequest;
import com.example.gestionale_auto.iva.dto.RevisioneIvaMassivaRequest;
import com.example.gestionale_auto.iva.model.StatoLiquidazioneMargineGlobale;
import com.example.gestionale_auto.iva.model.ConfigurazioneIva;
import com.example.gestionale_auto.iva.model.MetodoMargine;
import com.example.gestionale_auto.iva.model.StatoConfigurazioneIva;
import com.example.gestionale_auto.iva.model.StatoLiquidazionePeriodicaIva;
import com.example.gestionale_auto.iva.repository.LiquidazioneMargineGlobaleRepository;
import com.example.gestionale_auto.iva.repository.ConfigurazioneIvaRepository;
import com.example.gestionale_auto.iva.repository.LiquidazionePeriodicaIvaRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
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

    private ConfigurazioneIvaRepository configurazioneGlobaleConfermata() {
        ConfigurazioneIvaRepository repository = mock(ConfigurazioneIvaRepository.class);
        ConfigurazioneIva config = new ConfigurazioneIva();
        config.setMetodoMargine(MetodoMargine.GLOBALE);
        config.setStato(StatoConfigurazioneIva.CONFERMATA);
        config.setRegimeFiscale(ConfigurazioneIva.RegimeFiscale.MARGINE);
        config.setValidaDal(LocalDate.of(2026, 1, 1));
        when(repository.findById(1L)).thenReturn(Optional.of(config));
        return repository;
    }

    private RevisioneIvaService service(DocumentoAmministrativoRepository documents,
            LiquidazionePeriodicaIvaRepository vatPeriods, LiquidazioneMargineGlobaleRepository marginPeriods) {
        AutoRepository autoRepository = mock(AutoRepository.class);
        when(autoRepository.existsById(anyLong())).thenReturn(true);
        com.example.gestionale_auto.model.Auto vehicle = new com.example.gestionale_auto.model.Auto();
        vehicle.setId(41L);
        when(autoRepository.findAll()).thenReturn(List.of(vehicle));
        return new RevisioneIvaService(documents, vatPeriods, marginPeriods,
            new ObjectMapper(), mock(MargineGlobaleSimulator.class), autoRepository, configurazioneGlobaleConfermata());
    }

    private RevisioneIvaService service(DocumentoAmministrativoRepository documents,
            LiquidazionePeriodicaIvaRepository vatPeriods, LiquidazioneMargineGlobaleRepository marginPeriods,
            MargineGlobaleSimulator simulator) {
        AutoRepository autoRepository = mock(AutoRepository.class);
        when(autoRepository.existsById(anyLong())).thenReturn(true);
        com.example.gestionale_auto.model.Auto vehicle = new com.example.gestionale_auto.model.Auto();
        vehicle.setId(41L);
        when(autoRepository.findAll()).thenReturn(List.of(vehicle));
        return new RevisioneIvaService(documents, vatPeriods, marginPeriods, new ObjectMapper(), simulator,
            autoRepository, configurazioneGlobaleConfermata());
    }

    private DocumentoAmministrativo document() {
        DocumentoAmministrativo d = new DocumentoAmministrativo();
        d.setId(41L);
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        var cliente = new com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa();
        cliente.setId(8L); cliente.setDenominazione("Cliente sintetico");
        cliente.setRuolo(com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa.Ruolo.CLIENTE);
        d.setAnagrafica(cliente);
        d.setDataDocumento(LocalDate.of(2026, 10, 15));
        d.setNumeroDocumento("FT-41");
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00",
             "imposta":"22.00","esigibilitaIva":"I","riferimentoNormativo":null,
             "speseAccessorie":"0.00","arrotondamento":"0.00"}]}
            """));
        d.setImponibile(new BigDecimal("100.00"));
        d.setImposta(new BigDecimal("22.00"));
        d.setTotale(new BigDecimal("122.00"));
        return d;
    }

    private String snapshotConQuadratura(String json) {
        try {
            ObjectMapper mapper = new ObjectMapper();
            com.fasterxml.jackson.databind.node.ObjectNode root = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(json);
            root.put("rianalisiSnapshotVersione", 4);
            com.fasterxml.jackson.databind.node.ObjectNode fields = root.with("campiDocumento");
            fields.put("versioneParserIva", 4);
            com.fasterxml.jackson.databind.node.ObjectNode quadratura = mapper.createObjectNode();
            quadratura.put("coerente", true);
            quadratura.put("coerenteRigheRiepiloghi", true);
            quadratura.put("coerenteTotaleDocumento", true);
            fields.set("quadraturaIva", quadratura);
            return mapper.writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalArgumentException("Fixture IVA non valida", e);
        }
    }

    @Test
    void elencoIncludeDocumentiSenzaSnapshotComeNonRianalizzabiliEConteggiCompleti() {
        DocumentoAmministrativo d = new DocumentoAmministrativo();
        d.setId(900L); d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setDataDocumento(DAL); d.setDatiEstratti(null);
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 5), 0));
        when(documents.findAllByDataDocumentoBetweenAndStatoNotAndDatiEstrattiIsNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), eq(DocumentoAmministrativo.Stato.ARCHIVIATO))).thenReturn(List.of(d));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));
        Map<String,Object> result = service.elenco(DAL, AL);
        assertEquals(1, result.get("totaleDocumenti"));
        assertEquals("COMPLETATA", result.get("statoElaborazione"));
        assertEquals(true, result.get("conteggiQuadraturaCoerenti"));
        @SuppressWarnings("unchecked") List<Map<String,Object>> rows = (List<Map<String,Object>>) result.get("documenti");
        assertEquals("NON_RIANALIZZABILE", rows.get(0).get("statoQuadratura"));
    }

    @Test
    void elencoContaSnapshotStaleTraLeAnomalieENonTraIConformi() {
        DocumentoAmministrativo senzaSnapshot = new DocumentoAmministrativo();
        senzaSnapshot.setId(900L);
        senzaSnapshot.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        senzaSnapshot.setDataDocumento(DAL);
        senzaSnapshot.setDatiEstratti(null);

        DocumentoAmministrativo stale = document();
        stale.setId(901L);
        stale.setDataDocumento(DAL);
        stale.setDatiEstratti("""
            {
              "campiDocumento": {
                "direzioneSuggerita": "VENDITA",
                "versioneParserIva": 2,
                "quadraturaIva": {"coerente": true, "anomalie": []},
                "datiBeniServiziCompleti": {
                  "DettaglioLinee": [
                    {"NumeroLinea": 1, "Descrizione": "Servizio generico", "AliquotaIVA": "22.00", "PrezzoTotale": "100.00"}
                  ]
                }
              },
              "riepiloghiIva": [
                {"aliquotaIva": "22.00", "natura": null, "imponibile": "100.00", "imposta": "22.00"}
              ]
            }
            """);

        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(stale), PageRequest.of(0, 5), 1));
        when(documents.findAllByDataDocumentoBetweenAndStatoNotAndDatiEstrattiIsNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), eq(DocumentoAmministrativo.Stato.ARCHIVIATO)))
            .thenReturn(List.of(senzaSnapshot));

        Map<String,Object> result = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class))
            .elenco(DAL, AL);

        assertEquals(2, result.get("documentiElaborati"));
        assertEquals(0L, result.get("documentiCoerenti"));
        assertEquals(0L, result.get("documentiConAnomalie"));
        assertEquals(1L, result.get("snapshotObsoleti"));
        assertEquals(1L, result.get("nonRianalizzabili"));
        assertEquals(2L, result.get("documentiDaRianalizzare"));
        assertEquals(true, result.get("conteggiQuadraturaCoerenti"));
        @SuppressWarnings("unchecked") List<Map<String,Object>> rows = (List<Map<String,Object>>) result.get("documenti");
        assertEquals("STALE", rows.stream().filter(row -> Long.valueOf(901L).equals(row.get("documentoId")))
            .findFirst().orElseThrow().get("statoQuadratura"));
    }

    @Test
    void riconosceSpeseAccessorieDiRiepilogoComeComponenteEsplicitaDelDeltaAnalitico() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode fields = mapper.createObjectNode();
        fields.putObject("datiGeneraliCompleti").putObject("DatiGeneraliDocumento")
            .put("ImportoTotaleDocumento", "1332.24");
        ArrayNode summaries = mapper.createArrayNode();
        summaries.addObject().put("aliquotaIva", "22.00").put("imponibile", "1092.00")
            .put("imposta", "240.24").put("speseAccessorie", "42.00");
        ArrayNode lines = mapper.createArrayNode();
        lines.addObject().put("numero", "1").put("aliquotaIva", "22.00")
            .put("prezzoTotale", "1050.00");
        RevisioneIvaService service = service(mock(DocumentoAmministrativoRepository.class),
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));
        java.lang.reflect.Method method = RevisioneIvaService.class.getDeclaredMethod(
            "quadraturaSnapshot", JsonNode.class, JsonNode.class, JsonNode.class);
        method.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String,Object> result = (Map<String,Object>) method.invoke(service, fields, summaries, lines);
        @SuppressWarnings("unchecked")
        List<Map<String,Object>> groups = (List<Map<String,Object>>) result.get("gruppi");
        Map<String,Object> group = groups.get(0);
        assertEquals(new BigDecimal("1050.00"), group.get("dettaglioLinee"));
        assertEquals(new BigDecimal("42.00"), group.get("speseAccessorie"));
        assertEquals(new BigDecimal("-42.00"), group.get("differenzaPrimaDelleSpeseAccessorie"));
        assertEquals(new BigDecimal("0.00"), group.get("differenza"));
        assertEquals(Boolean.TRUE, group.get("speseAccessorieAggiunteAlRiepilogo"));
        assertEquals(Boolean.TRUE, group.get("coerente"));
    }

    @Test
    void bloccaRevisioneVenditaSenzaControparte() {
        DocumentoAmministrativo d = document();
        d.setAnagrafica(null);
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));
        assertThrows(ResponseStatusException.class, () -> service.conferma(41L, venditaOrdinaria()));
        verify(documents, never()).save(any());
    }

    @Test
    void classificaSnapshotSenzaRiepiloghiComeNonRianalizzabileE_NONComeErroreDiQuadratura() throws Exception {
        DocumentoAmministrativo d = document();
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},"riepiloghiIva":[]}
            """));
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        when(documents.findById(41L)).thenReturn(Optional.of(d));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));
        assertEquals("NON_RIANALIZZABILE", service.dettaglio(41L).get("statoQuadratura"));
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
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
             "origineRiepiloghiIva":"INSERIMENTO_MANUALE",
             "riepiloghiIvaManuali":[{"numeroRiga":1,"aliquotaIva":"22.00","natura":null,
               "imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I","origine":"INSERIMENTO_MANUALE"}]}
            """));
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
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[
               {"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"},
               {"aliquotaIva":"0.00","natura":"N4","imponibile":"20.00","imposta":"0.00","speseAccessorie":"2.50","arrotondamento":"0.01","riferimentoNormativo":"art. 10"},
               {"aliquotaIva":"0.00","natura":"N6.7","imponibile":"10.00","imposta":"0.00"},
               {"aliquotaIva":"10.00","natura":null,"imponibile":"50.00","imposta":"5.00"},
               {"aliquotaIva":"0.00","natura":"N3.1","imponibile":"30.00","imposta":"0.00"},
               {"aliquotaIva":"0.00","natura":"N5","imponibile":"200.00","imposta":"0.00"}
             ]}
            """));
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
    void dettaglioEsponeVersioneParserESnapshotObsoleto() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti(d.getDatiEstratti().replace("\"versioneParserIva\":4", "\"versioneParserIva\":1"));
        when(documents.findById(41L)).thenReturn(Optional.of(d));
        Map<String, Object> result = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class)).dettaglio(41L);
        assertEquals(1, result.get("versioneParserSnapshot"));
        assertEquals(4, result.get("versioneParserCorrente"));
        assertEquals(true, result.get("snapshotStale"));
        assertEquals(1, result.get("conteggioRiepiloghiIva"));
    }

    @Test
    void impedisceConfermaIvaSuDocumentoArchiviato() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        d.setStato(DocumentoAmministrativo.Stato.ARCHIVIATO);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        var error = assertThrows(ResponseStatusException.class, () -> service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class))
            .conferma(41L, venditaOrdinaria()));
        assertEquals(409, error.getStatusCode().value());
        verify(documents, never()).save(any());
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
        d.setDatiEstratti(snapshotConQuadratura("""
            {"riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.03"}]}
            """));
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
        d.setDatiEstratti(snapshotConQuadratura("""
            {"riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N6.7","imponibile":"100.00","imposta":"0.00"}]}
            """));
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
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO","tipoDocumento":"TD18"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}]}
            """));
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
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO","tipoDocumento":"TD01"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N4","imponibile":"100.00","imposta":"0.00",
             "esigibilitaIva":"I","riferimentoNormativo":"art. 10, n. 27-quinquies, DPR 633/72"}]}
            """));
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
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO","tipoDocumento":"TD01"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N4","imponibile":"100.00","imposta":"0.00",
             "esigibilitaIva":"I","riferimentoNormativo":"art. 37, comma 1, lettera gg), D.Lgs. 10/2026"}]}
            """));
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
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO","tipoDocumento":"TD17"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N6.7","imponibile":"100.00","imposta":"22.00",
             "esigibilitaIva":"I","riferimentoNormativo":"art. 17, DPR 633/72"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"ACQUISTO","righe":[{
               "numeroRiga":1,"trattamento":"REVERSE_CHARGE","classificazione":"SPESA_RIPARAZIONE_MARGINE",
               "imponibileConfermato":"100.00","impostaConfermata":"22.00","percentualeDetraibilita":"0",
               "aliquotaConfermata":"22","aliquotaMargine":"22","ammessaAlMargine":true,"veicoloId":"41",
               "xmlOriginale":{"aliquotaIva":"0.00","natura":"N6.7","esigibilitaIva":"I"},
               "documentoOrigineId":""}]}}
            """));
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
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA","tipoDocumento":"TD01"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N3.1","imponibile":"100.00","imposta":"0.00",
             "esigibilitaIva":"I","riferimentoNormativo":"art. 8, comma 1, DPR 633/72"}]}
            """));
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
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"ACQUISTO","righe":[
               {"numeroRiga":1,"trattamento":"REGIME_MARGINE","classificazione":"SPESA_RIPARAZIONE_MARGINE",
                "imponibileConfermato":"100.00","impostaConfermata":"22.00","percentualeDetraibilita":"0",
                "ammessaAlMargine":true,"tipoSpesa":"RIPARAZIONE","veicoloId":"41",
                "xmlOriginale":{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I","speseAccessorie":"10.00","arrotondamento":"0.01"}}]}}
            """));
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
    void scansioneDi50DocumentiUsaPaginaDa50PerRidurreRoundTrip() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        List<DocumentoAmministrativo> all = new java.util.ArrayList<>();
        for (long id = 100; id < 150; id++) {
            DocumentoAmministrativo d = document();
            d.setId(id);
            d.setNumeroDocumento("FT-" + id);
            d.setDatiEstratti(snapshotConQuadratura("""
                {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
                 "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}]}
                """));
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
        verify(documents, times(1)).findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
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
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA","tipoDocumento":"TD01"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N5","imponibile":"122.00","imposta":"0.00","esigibilitaIva":"I"}]}
            """));
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Map<String, Object> result = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class))
            .prevalidaN5(41L, new com.example.gestionale_auto.iva.dto.PrevalidazioneMargineN5Request(
                "41", new BigDecimal("22.00"), "Fattura N5 e provenienza veicolo controllate",
                "PRIVATO", true, true, "Fascicolo acquisto veicolo #41"));

        JsonNode saved = new ObjectMapper().readTree(d.getDatiEstratti());
        assertEquals(true, result.get("prevalidata"));
        assertEquals("41", saved.path("prevalidazioneMargineN5").path("veicoloId").asText());
        assertEquals(1, saved.path("auditRevisioneIva").size());
        assertTrue(saved.path("revisioneIva").isMissingNode());
        verify(documents).save(d);
    }

    @Test
    void prevalidaN5RestituisceCodiceRegimeNonValidatoEStatoDaVerificare() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        ConfigurazioneIvaRepository config = mock(ConfigurazioneIvaRepository.class);
        AutoRepository autos = mock(AutoRepository.class);
        when(autos.existsById(41L)).thenReturn(true);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA","tipoDocumento":"TD01"},
             "riepiloghiIva":[{"aliquotaIva":"0","natura":"N5","imponibile":"100","imposta":"0","esigibilitaIva":"I"}]}
            """));
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        when(config.findById(1L)).thenReturn(Optional.empty());
        RevisioneIvaService service = new RevisioneIvaService(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class),
            new ObjectMapper(), mock(MargineGlobaleSimulator.class), autos, config);
        ResponseStatusException error = assertThrows(ResponseStatusException.class, () -> service.prevalidaN5(41L,
            new com.example.gestionale_auto.iva.dto.PrevalidazioneMargineN5Request(
                "41", new BigDecimal("22"), "Verifica sintetica", "PRIVATO", true, true, "Fascicolo sintetico")));
        assertTrue(error.getReason().contains("REGIME_NON_VALIDATO"));
        assertTrue(error.getReason().contains("DA_VERIFICARE"));
        verify(documents, never()).save(any());
    }

    @Test
    void prevalidaN5BloccaSeTipoDocumentoXmlNonEIdentificato() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N5","imponibile":"122.00","imposta":"0.00","esigibilitaIva":"I"}]}
            """));
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));

        assertThrows(ResponseStatusException.class, () -> service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class))
            .prevalidaN5(41L, new com.example.gestionale_auto.iva.dto.PrevalidazioneMargineN5Request(
                "41", new BigDecimal("22.00"), "Documento e provenienza verificati",
                "PRIVATO", true, true, "Fascicolo #41")));
        verify(documents, never()).save(any());
    }

    @Test
    void confermaMassivaAccettaSoloN5ConVeicoloEAliquotaMargineDocumentati() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA","tipoDocumento":"TD01","veicoloId":"41","aliquotaMargine":"22.00","ammessaAlMargine":true},
             "prevalidazioneMargineN5":{"ammessaAlMargine":true,"veicoloId":"41","aliquotaMargine":"22.00","motivo":"Fattura N5 verificata e collegata al VIN","provenienzaVerificata":true,"mancataDetrazioneDocumentata":true,"riferimentoProva":"Fascicolo #41","tipologiaCedente":"PRIVATO"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N5","imponibile":"122.00",
             "imposta":"0.00","esigibilitaIva":"I"}]}
            """));
        when(documents.findById(41L)).thenReturn(Optional.of(d));
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vatPeriods, marginPeriods);
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        RevisioneIvaService service = service(documents, vatPeriods, marginPeriods);
        Map<String, Object> preview = service.anteprimaConfermaMassiva(
            new RevisioneIvaMassivaRequest(DAL, AL, List.of(41L)));
        assertEquals(1, preview.get("documentiEleggibili"));
        String token = (String) preview.get("previewToken");
        Map<String, Object> result = service.confermaMassiva(
            new RevisioneIvaMassivaRequest(DAL, AL, List.of(41L), token, "test-operazione-41"));

        assertEquals(1, result.get("confermatiStaging"));
        JsonNode saved = new ObjectMapper().readTree(d.getDatiEstratti());
        JsonNode row = saved.path("revisioneIva").path("righe").get(0);
        assertEquals("REGIME_MARGINE", row.path("trattamento").asText());
        assertEquals("VENDITA_VEICOLO_MARGINE", row.path("classificazione").asText());

        Map<String, Object> retry = service.confermaMassiva(
            new RevisioneIvaMassivaRequest(DAL, AL, List.of(41L), token, "test-operazione-41"));
        assertEquals(0, retry.get("confermatiStaging"));
        assertEquals(true, retry.get("idempotente"));
        assertEquals("test-operazione-41", saved.path("revisioneIva").path("operazioneId").asText());
        assertEquals(2, saved.path("auditRevisioneIva").size());
    }

    @Test
    void confermaMassivaBloccaAliquoteOrdinarieEQualsiasiNaturaDiversaDaN5() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        when(documents.findById(41L)).thenReturn(Optional.of(d));
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA","veicoloId":"41","aliquotaMargine":"22"},
             "riepiloghiIva":[{"aliquotaIva":"22","natura":null,"imponibile":"100","imposta":"22","esigibilitaIva":"I"}]}
            """));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));
        Map<String, Object> preview = service.anteprimaConfermaMassiva(
            new RevisioneIvaMassivaRequest(DAL, AL, List.of(41L)));
        Map<String, Object> result = service.confermaMassiva(new RevisioneIvaMassivaRequest(
            DAL, AL, List.of(41L), (String) preview.get("previewToken"), "test-operazione-blocked"));
        assertEquals(0, result.get("confermatiStaging"));
        assertEquals(1, result.get("bloccati"));
        verify(documents, never()).save(any());
    }


    @Test
    void aliquoteMultipleSonoRipartiteDalSimulatoreSecondoCorrispettivi() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        MargineGlobaleSimulator simulator = mock(MargineGlobaleSimulator.class);
        DocumentoAmministrativo first = document();
        first.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"0","natura":"N5","imponibile":"100","imposta":"0"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"REGIME_MARGINE","classificazione":"VENDITA_VEICOLO_MARGINE",
                "imponibileConfermato":"100","impostaConfermata":"0","veicoloId":"41","aliquotaMargine":"22",
                "xmlOriginale":{"aliquotaIva":"0","natura":"N5","imponibile":"100","imposta":"0"}}]}}
            """));
        DocumentoAmministrativo second = document();
        second.setId(42L);
        second.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"0","natura":"N5","imponibile":"100","imposta":"0"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"REGIME_MARGINE","classificazione":"VENDITA_VEICOLO_MARGINE",
                "imponibileConfermato":"100","impostaConfermata":"0","veicoloId":"42","aliquotaMargine":"10",
                "xmlOriginale":{"aliquotaIva":"0","natura":"N5","imponibile":"100","imposta":"0"}}]}}
            """));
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
        sale.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"ORDINARIO","classificazione":"VENDITA_ORDINARIA",
                "imponibileConfermato":"100.00","impostaConfermata":"22.00","xmlOriginale":
                {"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}}]}}
            """));
        DocumentoAmministrativo credit = document();
        credit.setId(42L);
        credit.setTipo(DocumentoAmministrativo.Tipo.NOTA_CREDITO);
        credit.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"20.00","imposta":"4.40","esigibilitaIva":"I"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"ORDINARIO","classificazione":"VENDITA_ORDINARIA",
                "imponibileConfermato":"20.00","impostaConfermata":"4.40","xmlOriginale":
                {"aliquotaIva":"22.00","natura":null,"imponibile":"20.00","imposta":"4.40","esigibilitaIva":"I"}}]}}
            """));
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
        sale.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"ORDINARIO","classificazione":"VENDITA_ORDINARIA",
                "imponibileConfermato":"100.00","impostaConfermata":"22.00","xmlOriginale":
                {"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}}]}}
            """));
        DocumentoAmministrativo debit = document();
        debit.setId(42L);
        debit.setTipo(DocumentoAmministrativo.Tipo.NOTA_DEBITO);
        debit.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"20.00","imposta":"4.40","esigibilitaIva":"I"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"ORDINARIO","classificazione":"VENDITA_ORDINARIA",
                "imponibileConfermato":"20.00","impostaConfermata":"4.40","xmlOriginale":
                {"aliquotaIva":"22.00","natura":null,"imponibile":"20.00","imposta":"4.40","esigibilitaIva":"I"}}]}}
            """));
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
        confirmed.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"D"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"ORDINARIO","classificazione":"VENDITA_ORDINARIA",
                "imponibileConfermato":"100.00","impostaConfermata":"22.00","xmlOriginale":
                {"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"D"}}]}}
            """));
        DocumentoAmministrativo pending = document();
        pending.setId(42L);
        pending.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},"riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"50.00","imposta":"11.00","esigibilitaIva":"I"}]}
            """));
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
        assertEquals(false, result.get("saldoUfficialeDisponibile"));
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
        d.setDatiEstratti(snapshotConQuadratura("""
            {"riepiloghiIva":[{"aliquotaIva":"22.00","imponibile":"100.00","imposta":"22.00"}],
             "campiDocumento":{"importoTotaleDocumento":"172.00",
              "datiBeniServiziCompleti":{
               "DettaglioLinee":[
                {"NumeroLinea":"1","AliquotaIVA":"22.00","PrezzoTotale":"100.00"},
                {"NumeroLinea":"2","AliquotaIVA":"0.00","Natura":"N5","PrezzoTotale":"50.00"}
               ],
               "DatiRiepilogo":[
                {"AliquotaIVA":"22.00","ImponibileImporto":"100.00","Imposta":"22.00","EsigibilitaIVA":"I"},
                {"AliquotaIVA":"0.00","Natura":"N5","ImponibileImporto":"50.00","Imposta":"0.00","EsigibilitaIVA":"I","RiferimentoNormativo":"Regime del margine"}
               ]}}}
            """));
        ObjectMapper legacyMapper = new ObjectMapper();
        JsonNode legacyRoot = legacyMapper.readTree(d.getDatiEstratti());
        ((com.fasterxml.jackson.databind.node.ObjectNode) legacyRoot).remove("rianalisiSnapshotVersione");
        ((com.fasterxml.jackson.databind.node.ObjectNode) legacyRoot.path("campiDocumento")).put("versioneParserIva", 2);
        d.setDatiEstratti(legacyMapper.writeValueAsString(legacyRoot));
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(d), PageRequest.of(0, 25), 1));
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));

        String originalSnapshot = d.getDatiEstratti();
        Map<String, Object> preview = service.anteprimaRianalisiSnapshot(DAL, AL);
        assertEquals("ANTEPRIMA_NON_MUTANTE", preview.get("modalita"));
        assertEquals(false, preview.get("modifichePersistite"));
        assertEquals(1, preview.get("stale"));
        assertEquals(originalSnapshot, d.getDatiEstratti());
        verify(documents, never()).save(any());

        Map<String, Object> first = service.rianalizzaSnapshot(DAL, AL);
        assertEquals(0, first.get("stale"));
        assertEquals(1, first.get("rianalizzati"));
        JsonNode recovered = new ObjectMapper().readTree(d.getDatiEstratti()).path("riepiloghiIva");
        assertEquals(2, recovered.size());
        assertEquals("N5", recovered.get(1).path("natura").asText());
        assertEquals("Regime del margine", recovered.get(1).path("riferimentoNormativo").asText());
        assertEquals(1, first.get("corretti"));
        Map<?, ?> before = (Map<?, ?>) first.get("anteprimaPrima");
        Map<?, ?> after = (Map<?, ?>) first.get("anteprimaDopo");
        assertEquals(1, before.get("numeroRiepiloghi"));
        assertEquals(2, after.get("numeroRiepiloghi"));
        assertEquals(new BigDecimal("100.00"), before.get("totaleImponibile"));
        assertEquals(new BigDecimal("22.00"), before.get("totaleImposta"));
        assertEquals(new BigDecimal("150.00"), after.get("totaleImponibile"));
        assertEquals(new BigDecimal("22.00"), after.get("totaleImposta"));

        Map<String, Object> second = service.rianalizzaSnapshot(DAL, AL);
        assertEquals(1, second.get("invariati"));
        assertEquals(0, second.get("corretti"));
        verify(documents, times(1)).save(d);
    }

    @Test
    void rianalisiQ4SenzaDocumentiRitornaEsitoVuotoEsplicitoERetrySicuro() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(LocalDate.of(2026, 10, 1)), eq(LocalDate.of(2026, 12, 31)), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 25), 0));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));

        Map<String, Object> first = service.rianalizzaSnapshot(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31));
        Map<String, Object> retry = service.rianalizzaSnapshot(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31));

        assertEquals(true, first.get("periodoVuoto"));
        assertEquals("Nessun documento con snapshot XML nel periodo selezionato: rianalisi completata senza modifiche.", first.get("messaggio"));
        assertEquals(0, first.get("analizzati"));
        assertEquals(0, retry.get("corretti"));
        assertEquals(0, retry.get("invariati"));
        verify(documents, never()).save(any());
    }

    @Test
    void scenariAlternativiIncludonoNonConfermatiSenzaProporreSaldoUfficiale() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        MargineGlobaleSimulator simulator = mock(MargineGlobaleSimulator.class);
        DocumentoAmministrativo purchase = document();
        purchase.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        purchase.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}]}
            """));
        DocumentoAmministrativo sale = document();
        sale.setId(42L);
        sale.setTipo(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        sale.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"300.00","imposta":"66.00","esigibilitaIva":"I"}]}
            """));
        DocumentoAmministrativo n5 = document();
        n5.setId(43L);
        n5.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        n5.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N5","imponibile":"50.00","imposta":"0.00","esigibilitaIva":"I"}]}
            """));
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
        purchase.setDatiEstratti(snapshotConQuadratura("""
            {"riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00","imposta":"22.00"}]}
            """));
        DocumentoAmministrativo creditNote = document();
        creditNote.setId(42L);
        creditNote.setTipo(DocumentoAmministrativo.Tipo.NOTA_CREDITO);
        creditNote.setDatiEstratti(snapshotConQuadratura("""
            {"riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"20.00","imposta":"4.40"}]}
            """));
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
    void q3Aggrega50DocumentiE66RiepiloghiSenzaPerdereCodiciIva() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        MargineGlobaleSimulator simulator = mock(MargineGlobaleSimulator.class);
        ObjectMapper mapper = new ObjectMapper();
        List<DocumentoAmministrativo> items = new java.util.ArrayList<>();
        long id = 1000;
        int detailLines = 0;
        int summaryRows = 0;
        int[] taxableCents22 = {10305,10224,9959,9795,10150,9922,9971,9926,9800,9922,10004,9907,9966,9727,10341,10255,9944,9935,10209,10122,9996,9828,10143,9982,19979,19671,20319,19935,19886,19853,20167,20000,19997,20054,20038,19943,20031,19918,81435};
        for (int n = 0; n < taxableCents22.length; n++) {
            DocumentoAmministrativo d = new DocumentoAmministrativo();
            d.setId(id++);
            d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
            d.setDataDocumento(LocalDate.of(2026, 7, 3 + (n % 20)));
            var root = mapper.createObjectNode();
            var fields = root.putObject("campiDocumento");
            fields.put("direzioneSuggerita", "ACQUISTO");
            fields.put("versioneParserIva", 4);
            fields.put("conteggioRigheDettaglio", 2);
            fields.putObject("quadraturaIva").put("coerente", true);
            var summaries = root.putArray("riepiloghiIva");
            BigDecimal base22 = BigDecimal.valueOf(taxableCents22[n], 2);
            BigDecimal tax22 = base22.multiply(new BigDecimal("22")).divide(new BigDecimal("100"), 2, java.math.RoundingMode.HALF_UP);
            addSummary(summaries, "22.00", null, base22, tax22);
            if (n >= 24) {
                BigDecimal n1Base = n == 38 ? new BigDecimal("1571.30") : new BigDecimal("100.00");
                addSummary(summaries, "0.00", "N1", n1Base, BigDecimal.ZERO);
            }
            if (n == 38) addSummary(summaries, "0.00", "N4", new BigDecimal("10.40"), BigDecimal.ZERO);
            var detailRows = fields.putObject("datiBeniServiziCompleti").putArray("DettaglioLinee");
            for (var summary : summaries) {
                var detail = detailRows.addObject();
                detail.put("AliquotaIVA", summary.path("aliquotaIva").asText());
                if (summary.hasNonNull("natura")) detail.put("Natura", summary.path("natura").asText());
                detail.put("PrezzoTotale", summary.path("imponibile").asText());
            }
            if (n < 23) {
                var extraDetail = detailRows.addObject();
                extraDetail.put("AliquotaIVA", "22.00");
                extraDetail.put("PrezzoTotale", "0.00");
            }
            d.setDatiEstratti(mapper.writeValueAsString(root));
            items.add(d);
            summaryRows += summaries.size();
            detailLines += 2;
        }
        for (int n = 0; n < 10; n++) {
            DocumentoAmministrativo d = new DocumentoAmministrativo();
            d.setId(id++); d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
            d.setDataDocumento(LocalDate.of(2026, 8, 1 + n));
            var root = mapper.createObjectNode();
            var fields = root.putObject("campiDocumento");
            fields.put("direzioneSuggerita", "ACQUISTO"); fields.put("versioneParserIva", 4);
            fields.put("conteggioRigheDettaglio", 1); fields.putObject("quadraturaIva").put("coerente", true);
            var summaries = root.putArray("riepiloghiIva");
            addSummary(summaries, "0.00", "N5", new BigDecimal("3439.00"), BigDecimal.ZERO);
            var detailRows = fields.putObject("datiBeniServiziCompleti").putArray("DettaglioLinee");
            var detail = detailRows.addObject(); detail.put("AliquotaIVA", "0.00"); detail.put("Natura", "N5"); detail.put("PrezzoTotale", "3439.00");
            d.setDatiEstratti(mapper.writeValueAsString(root)); items.add(d);
            summaryRows++; detailLines++;
        }
        DocumentoAmministrativo tenPercent = new DocumentoAmministrativo();
        tenPercent.setId(id++); tenPercent.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        tenPercent.setDataDocumento(LocalDate.of(2026, 9, 1));
        var tenRoot = mapper.createObjectNode();
        var tenFields = tenRoot.putObject("campiDocumento");
        tenFields.put("direzioneSuggerita", "ACQUISTO"); tenFields.put("versioneParserIva", 4);
        tenFields.put("conteggioRigheDettaglio", 1); tenFields.putObject("quadraturaIva").put("coerente", true);
        var tenRows = tenRoot.putArray("riepiloghiIva");
        addSummary(tenRows, "10.00", null, new BigDecimal("39.64"), new BigDecimal("3.96"));
        var tenDetails = tenFields.putObject("datiBeniServiziCompleti").putArray("DettaglioLinee");
        var tenDetail = tenDetails.addObject(); tenDetail.put("AliquotaIVA", "10.00"); tenDetail.put("PrezzoTotale", "39.64");
        tenPercent.setDatiEstratti(mapper.writeValueAsString(tenRoot)); items.add(tenPercent);
        summaryRows++; detailLines++;

        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(LocalDate.of(2026, 7, 1)), eq(LocalDate.of(2026, 9, 30)), any(Pageable.class)))
            .thenReturn(new PageImpl<>(items, PageRequest.of(0, 100), items.size()));
        MargineGlobaleSimulator.Risultato empty = new MargineGlobaleSimulator.Risultato(false,
            "ANTEPRIMA_NON_PERSISTENTE", 2026, 3, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of(),
            List.of(), List.of(), "test");
        when(simulator.simula(any(MargineGlobaleSimulator.Richiesta.class))).thenReturn(empty);

        Map<String, Object> result = service(documents, mock(LiquidazionePeriodicaIvaRepository.class),
            mock(LiquidazioneMargineGlobaleRepository.class), simulator)
            .anteprimaAggregata(LocalDate.of(2026, 7, 1), LocalDate.of(2026, 9, 30), new BigDecimal("100.00"), new BigDecimal("200.00"));

        assertEquals("2026-12-28.29", result.get("versioneEndpoint"));
        assertEquals("2026-12-28.29", result.get("versioneContratto"));
        assertEquals(50, result.get("documentiAnalizzati"));
        assertEquals(50, result.get("totaleDocumentiUnici"));
        assertEquals(66, result.get("riepiloghiAnalizzati"));
        assertEquals(89, result.get("righeDettaglioAnalizzate"));
        assertEquals(50, result.get("documentiConQuadraturaOk"));
        assertEquals(0, result.get("documentiConQuadraturaKo"));
        assertEquals(new BigDecimal("1327.41"), result.get("totaleImpostaXml"));
        assertEquals(new BigDecimal("1327.41"), result.get("totaleImpostaCalcolata"));
        assertEquals(new BigDecimal("0.00"), result.get("differenzaImpostaXmlCalcolata"));
        List<?> groups = (List<?>) result.get("gruppiIva");
        BigDecimal aggregateGross = groups.stream().map(g -> (Map<?, ?>) g)
            .map(g -> (BigDecimal) g.get("imponibileXml"))
            .reduce(BigDecimal.ZERO, BigDecimal::add)
            .add(groups.stream().map(g -> (Map<?, ?>) g)
                .map(g -> (BigDecimal) g.get("impostaXml")).reduce(BigDecimal.ZERO, BigDecimal::add));
        assertEquals(new BigDecimal("44754.34"), aggregateGross);
        Map<?, ?> rate22 = (Map<?, ?>) groups.stream().filter(g -> ((Map<?, ?>) g).get("chiave").toString().contains("Aliquota 22.00")).findFirst().orElseThrow();
        assertEquals(new BigDecimal("6015.59"), rate22.get("imponibileXml"));
        assertEquals(39, rate22.get("documentiDistinti"));
        assertEquals(39, rate22.get("numeroRiepiloghi"));
        assertEquals(62, rate22.get("numeroRigheDettaglio"));
        assertEquals(new BigDecimal("1323.45"), rate22.get("impostaXml"));
        Map<?, ?> n5 = (Map<?, ?>) groups.stream().filter(g -> ((Map<?, ?>) g).get("chiave").toString().contains("Natura N5")).findFirst().orElseThrow();
        assertEquals(new BigDecimal("34390.00"), n5.get("imponibileXml"));
        assertEquals(10, n5.get("documentiDistinti"));
        assertEquals(10, n5.get("numeroRiepiloghi"));
        assertEquals(10, n5.get("numeroRigheDettaglio"));
        Map<?, ?> n1 = (Map<?, ?>) groups.stream().filter(g -> ((Map<?, ?>) g).get("chiave").toString().contains("Natura N1")).findFirst().orElseThrow();
        assertEquals(new BigDecimal("2971.30"), n1.get("imponibileXml"));
        assertEquals(15, n1.get("documentiDistinti"));
        assertEquals(15, n1.get("numeroRiepiloghi"));
        assertEquals(15, n1.get("numeroRigheDettaglio"));
        Map<?, ?> n4 = (Map<?, ?>) groups.stream().filter(g -> ((Map<?, ?>) g).get("chiave").toString().contains("Natura N4")).findFirst().orElseThrow();
        assertEquals(new BigDecimal("10.40"), n4.get("imponibileXml"));
        assertEquals(1, n4.get("documentiDistinti"));
        assertEquals(1, n4.get("numeroRiepiloghi"));
        assertEquals(1, n4.get("numeroRigheDettaglio"));
        Map<?, ?> ten = (Map<?, ?>) groups.stream().filter(g -> ((Map<?, ?>) g).get("chiave").toString().contains("Aliquota 10.00")).findFirst().orElseThrow();
        assertEquals(new BigDecimal("39.64"), ten.get("imponibileXml"));
        assertEquals(new BigDecimal("3.96"), ten.get("impostaXml"));
        assertEquals(1, ten.get("documentiDistinti"));
        assertEquals(1, ten.get("numeroRiepiloghi"));
        assertEquals(1, ten.get("numeroRigheDettaglio"));
        Map<?, ?> scenarios = (Map<?, ?>) result.get("scenariStimati");
        Map<?, ?> ordinary = (Map<?, ?>) scenarios.get("ordinario");
        Map<?, ?> margin = (Map<?, ?>) scenarios.get("margine");
        assertEquals(new BigDecimal("41772.64"), margin.get("acquistiLordi"));
        assertEquals(new BigDecimal("40445.23"), margin.get("imponibileAcquistiScenario"));
        assertEquals(new BigDecimal("40445.23"), ordinary.get("imponibileAcquistiScenario"));
        assertEquals(new BigDecimal("100.00"), margin.get("riportoNegativoIniziale"));
        assertEquals(new BigDecimal("200.00"), margin.get("creditoIvaPrecedente"));
        assertEquals(new BigDecimal("200.00"), ordinary.get("creditoIvaPrecedente"));
        assertEquals(new BigDecimal("41872.64"), margin.get("riportoNegativoFinale"));
        assertEquals(new BigDecimal("1327.41"), ordinary.get("ivaCreditoStimata100"));
        assertEquals(new BigDecimal("0.00"), ordinary.get("ivaCreditoStimata0"));
        assertEquals(true, margin.get("scenarioStimato"));
        assertEquals(false, scenarios.get("saldoUfficialeDisponibile"));
        assertEquals(new BigDecimal("-200.00"), ordinary.get("saldoScenarioOrdinarioStimato0"));
        assertEquals(new BigDecimal("-1527.41"), ordinary.get("saldoScenarioOrdinarioStimato100"));
        assertNull(result.get("saldoIvaProposto"));
        assertEquals(false, result.get("anteprimaCompleta"));
    }

    private void addSummary(com.fasterxml.jackson.databind.node.ArrayNode rows, String rate, String nature,
            BigDecimal base, BigDecimal tax) {
        var row = rows.addObject();
        row.put("aliquotaIva", rate);
        if (nature != null) row.put("natura", nature);
        row.put("imponibile", base.toPlainString());
        row.put("imposta", tax.toPlainString());
        row.put("esigibilitaIva", "I");
    }

    @Test
    void periodoQ4VuotoRestituisceScenariNumericiStimatiESaldoUfficialeIndisponibile() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(LocalDate.of(2026, 10, 1)), eq(LocalDate.of(2026, 12, 31)), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 5), 0));
        MargineGlobaleSimulator simulator = mock(MargineGlobaleSimulator.class);
        MargineGlobaleSimulator.Risultato empty = new MargineGlobaleSimulator.Risultato(false,
            "ANTEPRIMA_NON_PERSISTENTE", 2026, 4, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of(),
            List.of(), List.of(), "test");
        when(simulator.simula(any(MargineGlobaleSimulator.Richiesta.class))).thenReturn(empty);

        Map<String, Object> result = service(documents, mock(LiquidazionePeriodicaIvaRepository.class),
            mock(LiquidazioneMargineGlobaleRepository.class), simulator)
            .anteprimaAggregata(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31), BigDecimal.ZERO, BigDecimal.ZERO);

        assertEquals(0, result.get("totaleDocumentiUnici"));
        assertEquals(0, result.get("riepiloghiAnalizzati"));
        assertNull(result.get("saldoIvaProposto"));
        assertEquals(false, result.get("saldoUfficialeDisponibile"));
        Map<?, ?> scenarios = (Map<?, ?>) result.get("scenariStimati");
        assertEquals(true, scenarios.get("soloStima"));
        assertEquals(false, scenarios.get("saldoUfficialeDisponibile"));
        assertEquals(new BigDecimal("0.00"), ((Map<?, ?>) scenarios.get("margine")).get("saldoScenarioMargineStimato"));
        assertEquals(new BigDecimal("0.00"), ((Map<?, ?>) scenarios.get("ordinario")).get("saldoScenarioOrdinarioStimato0"));
        assertEquals(new BigDecimal("0.00"), ((Map<?, ?>) scenarios.get("ordinario")).get("saldoScenarioOrdinarioStimato100"));
    }

    @Test
    void rianalisiQ4VenditaSingolaSuSnapshotLegacyEIdempotente() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo sale = document();
        sale.setId(97L);
        sale.setTipo(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        sale.setDataDocumento(LocalDate.of(2026, 11, 12));
        ObjectMapper mapper = new ObjectMapper();
        var root = mapper.readTree(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA","importoTotaleDocumento":"190.32",
              "datiBeniServiziCompleti":{
                "DettaglioLinee":[{"NumeroLinea":"1","AliquotaIVA":"22.00","PrezzoTotale":"156.00"}],
                "DatiRiepilogo":[{"AliquotaIVA":"22.00","ImponibileImporto":"156.00","Imposta":"34.32","EsigibilitaIVA":"I"}]}},
             "riepiloghiIva":[{"aliquotaIva":"22.00","imponibile":"156.00","imposta":"34.32","esigibilitaIva":"I"}]}
            """));
        ((com.fasterxml.jackson.databind.node.ObjectNode) root.path("campiDocumento")).put("versioneParserIva", 1);
        ((com.fasterxml.jackson.databind.node.ObjectNode) root.path("campiDocumento")).remove("quadraturaIva");
        sale.setDatiEstratti(mapper.writeValueAsString(root));
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(LocalDate.of(2026, 10, 1)), eq(LocalDate.of(2026, 12, 31)), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(sale), PageRequest.of(0, 25), 1));
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));

        Map<String, Object> first = service.rianalizzaSnapshot(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31));
        Map<String, Object> retry = service.rianalizzaSnapshot(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31));

        assertEquals(1, first.get("analizzati"));
        assertEquals(1, first.get("corretti"));
        assertEquals(1, retry.get("invariati"));
        assertEquals(0, retry.get("corretti"));
        verify(documents, times(1)).save(sale);
    }

    @Test
    void q4VenditaSingolaNonConfermataProduceDueScenariNumericiAlternativiSenzaDoppioConteggio() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo sale = document();
        sale.setId(96L);
        sale.setTipo(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        sale.setDataDocumento(LocalDate.of(2026, 11, 12));
        sale.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","imponibile":"156.00","imposta":"34.32","esigibilitaIva":"I"}]}
            """));
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(LocalDate.of(2026, 10, 1)), eq(LocalDate.of(2026, 12, 31)), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(sale), PageRequest.of(0, 5), 1));
        MargineGlobaleSimulator simulator = mock(MargineGlobaleSimulator.class);
        MargineGlobaleSimulator.Risultato empty = new MargineGlobaleSimulator.Risultato(false,
            "ANTEPRIMA_NON_PERSISTENTE", 2026, 4, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of(),
            List.of(), List.of(), "test");
        when(simulator.simula(any(MargineGlobaleSimulator.Richiesta.class))).thenReturn(empty);

        Map<String, Object> result = service(documents, mock(LiquidazionePeriodicaIvaRepository.class),
            mock(LiquidazioneMargineGlobaleRepository.class), simulator)
            .anteprimaAggregata(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31), BigDecimal.ZERO, BigDecimal.ZERO);

        assertEquals(1, result.get("totaleDocumentiUnici"));
        assertEquals(1, result.get("riepiloghiAnalizzati"));
        assertNull(result.get("saldoIvaProposto"));
        Map<?, ?> scenarios = (Map<?, ?>) result.get("scenariStimati");
        Map<?, ?> margin = (Map<?, ?>) scenarios.get("margine");
        Map<?, ?> ordinary = (Map<?, ?>) scenarios.get("ordinario");
        assertEquals(new BigDecimal("190.32"), margin.get("venditeLorde"));
        assertEquals(new BigDecimal("34.32"), margin.get("ivaStimataSulMargine"));
        assertEquals(new BigDecimal("34.32"), ordinary.get("ivaDebitoStimata"));
        assertEquals(new BigDecimal("34.32"), ordinary.get("saldoScenarioOrdinarioStimato0"));
        assertEquals(new BigDecimal("34.32"), margin.get("saldoScenarioMargineStimato"));
        assertEquals(false, scenarios.get("saldoUfficialeDisponibile"));
    }

    @Test
    void q4RigaMargineConTrattamentoOrdinarioNonGeneraIvaDebitoDuplicata() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo sale = document();
        sale.setId(91L); sale.setTipo(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        sale.setDataDocumento(LocalDate.of(2026, 11, 12));
        sale.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","imponibile":"156.00","imposta":"34.32","esigibilitaIva":"I"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"VENDITA","righe":[
               {"numeroRiga":1,"trattamento":"ORDINARIO","classificazione":"VENDITA_VEICOLO_MARGINE",
                "imponibileConfermato":"156.00","impostaConfermata":"34.32","ammessaAlMargine":true,
                "veicoloId":"41","aliquotaMargine":"22.00",
                "xmlOriginale":{"aliquotaIva":"22.00","natura":null,"imponibile":"156.00","imposta":"34.32","esigibilitaIva":"I"}}
             ]}}
            """));
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(LocalDate.of(2026, 10, 1)), eq(AL), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(sale), PageRequest.of(0, 5), 1));
        MargineGlobaleSimulator.Risultato empty = new MargineGlobaleSimulator.Risultato(false,
            "ANTEPRIMA_NON_PERSISTENTE", 2026, 4, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of(),
            List.of(), List.of(), "test");
        MargineGlobaleSimulator simulator = mock(MargineGlobaleSimulator.class);
        when(simulator.simula(any(MargineGlobaleSimulator.Richiesta.class))).thenReturn(empty);

        Map<String, Object> result = service(documents, mock(LiquidazionePeriodicaIvaRepository.class),
            mock(LiquidazioneMargineGlobaleRepository.class), simulator)
            .anteprimaAggregata(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31), BigDecimal.ZERO, BigDecimal.ZERO);

        assertEquals(BigDecimal.ZERO.setScale(2), result.get("ivaDebitoOrdinariaEReverse"));
        assertNull(result.get("saldoIvaProposto"));
        assertTrue(((List<?>) result.get("anomalie")).stream().anyMatch(a -> a.toString().contains("trattamento diverso da REGIME_MARGINE")));
        Map<?, ?> scenarios = (Map<?, ?>) result.get("scenariStimati");
        Map<?, ?> margin = (Map<?, ?>) scenarios.get("margine");
        Map<?, ?> ordinary = (Map<?, ?>) scenarios.get("ordinario");
        assertEquals(BigDecimal.ZERO.setScale(2), margin.get("ivaStimataSulMargine"));
        assertEquals(BigDecimal.ZERO.setScale(2), ordinary.get("ivaDebitoStimata"));
    }

    @Test
    void confermaBloccaN1ConAliquota22EImpostaZeroAncheConMotivoManuale() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":"N1","imponibile":"56.50","imposta":"0.00","esigibilitaIva":"I","riferimentoNormativo":"art. 15"}]}
            """));
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vatPeriods, marginPeriods);
        var request = new RevisioneIvaDocumentoRequest("ACQUISTO", "N1 verificata manualmente", List.of(
            new RigaRevisioneIvaRequest(1, "FUORI_CAMPO", new BigDecimal("56.50"), BigDecimal.ZERO,
                BigDecimal.ZERO, null, "FUORI_CAMPO", false, null, null, null, null)));
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service(documents, vatPeriods, marginPeriods).conferma(41L, request));
        assertTrue(error.getReason().contains("Natura N1 incompatibile"));
        verify(documents, never()).save(any());
    }


    @Test
    void n4ConfermataManualmenteRestaFissaENonBloccaSaldoONonVieneRiclassificata() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        d.setId(94L); d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setDataDocumento(LocalDate.of(2026, 8, 10));
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
             "riepiloghiIva":[{"aliquotaIva":"0.00","natura":"N4","imponibile":"10.40","imposta":"0.00","esigibilitaIva":"I","riferimentoNormativo":"art. 10"}],
             "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"ACQUISTO","righe":[
               {"numeroRiga":1,"trattamento":"ESENTE","classificazione":"ESENTE",
                "imponibileConfermato":"10.40","impostaConfermata":"0.00",
                "xmlOriginale":{"aliquotaIva":"0.00","natura":"N4","imponibile":"10.40","imposta":"0.00","esigibilitaIva":"I","riferimentoNormativo":"art. 10"}}
             ]}}
            """));
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(LocalDate.of(2026, 7, 1)), eq(LocalDate.of(2026, 9, 30)), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(d), PageRequest.of(0, 5), 1));
        MargineGlobaleSimulator.Risultato empty = new MargineGlobaleSimulator.Risultato(false,
            "ANTEPRIMA_NON_PERSISTENTE", 2026, 3, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of(),
            List.of(), List.of(), "test");
        MargineGlobaleSimulator simulator = mock(MargineGlobaleSimulator.class);
        when(simulator.simula(any(MargineGlobaleSimulator.Richiesta.class))).thenReturn(empty);

        Map<String, Object> result = service(documents, mock(LiquidazionePeriodicaIvaRepository.class),
            mock(LiquidazioneMargineGlobaleRepository.class), simulator)
            .anteprimaAggregata(LocalDate.of(2026, 7, 1), LocalDate.of(2026, 9, 30), BigDecimal.ZERO, BigDecimal.ZERO);

        assertEquals(true, result.get("anteprimaCompleta"));
        assertEquals(new BigDecimal("0.00"), result.get("saldoIvaProposto"));
        assertFalse(((List<?>) result.get("anomalie")).stream().anyMatch(a -> a.toString().contains("Natura N4")));
        Map<?, ?> scenarios = (Map<?, ?>) result.get("scenariStimati");
        assertEquals(new BigDecimal("10.40"), ((Map<?, ?>) scenarios.get("margine")).get("imponibileAcquistiScenario"));
        assertEquals(new BigDecimal("10.40"), ((Map<?, ?>) scenarios.get("ordinario")).get("imponibileAcquistiScenario"));
    }


    @Test
    void previewMassivaRifiutaInteroBatchSeUnSoloDocumentoNonEleggibile() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vat = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository margin = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo eligible = document();
        eligible.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA","tipoDocumento":"TD01"},
             "prevalidazioneMargineN5":{"ammessaAlMargine":true,"veicoloId":"41","aliquotaMargine":"22",
               "motivo":"Fascicolo verificato","tipologiaCedente":"PRIVATO","provenienzaVerificata":true,
               "mancataDetrazioneDocumentata":true,"riferimentoProva":"Fascicolo #41"},
             "riepiloghiIva":[{"aliquotaIva":"0","natura":"N5","imponibile":"122","imposta":"0","esigibilitaIva":"I"}]}
            """));
        DocumentoAmministrativo blocked = document();
        blocked.setId(42L);
        blocked.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA","tipoDocumento":"TD01"},
             "prevalidazioneMargineN5":{"ammessaAlMargine":true,"veicoloId":"41","aliquotaMargine":"22",
               "motivo":"Fascicolo verificato","tipologiaCedente":"PRIVATO","provenienzaVerificata":true,
               "mancataDetrazioneDocumentata":true,"riferimentoProva":"Fascicolo #41"},
             "riepiloghiIva":[{"aliquotaIva":"0","natura":"N4","imponibile":"122","imposta":"0","esigibilitaIva":"I"}]}
            """));
        when(documents.findById(41L)).thenReturn(Optional.of(eligible));
        when(documents.findById(42L)).thenReturn(Optional.of(blocked));
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(eligible));
        when(documents.findByIdForUpdate(42L)).thenReturn(Optional.of(blocked));
        periodoAperto(vat, margin);
        RevisioneIvaService service = service(documents, vat, margin);
        Map<String, Object> preview = service.anteprimaConfermaMassiva(
            new RevisioneIvaMassivaRequest(DAL, AL, List.of(41L, 42L)));
        assertEquals(1, preview.get("documentiEleggibili"));
        assertEquals(1, preview.get("documentiEsclusi"));

        Map<String, Object> result = service.confermaMassiva(new RevisioneIvaMassivaRequest(
            DAL, AL, List.of(41L, 42L), (String) preview.get("previewToken"), "batch-atomic-1"));
        assertEquals(0, result.get("confermatiStaging"));
        assertEquals(1, result.get("bloccati"));
        assertEquals(true, result.get("atomico"));
        verify(documents, never()).save(any());
        assertTrue(new ObjectMapper().readTree(eligible.getDatiEstratti()).path("revisioneIva").isMissingNode());
    }

    @Test
    void previewTokenStaleBloccaEsecuzioneSenzaScritture() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vat = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository margin = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA","tipoDocumento":"TD01"},
             "prevalidazioneMargineN5":{"ammessaAlMargine":true,"veicoloId":"41","aliquotaMargine":"22",
               "motivo":"Fascicolo verificato","tipologiaCedente":"PRIVATO","provenienzaVerificata":true,
               "mancataDetrazioneDocumentata":true,"riferimentoProva":"Fascicolo #41"},
             "riepiloghiIva":[{"aliquotaIva":"0","natura":"N5","imponibile":"122","imposta":"0","esigibilitaIva":"I"}]}
            """));
        when(documents.findById(41L)).thenReturn(Optional.of(d));
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        periodoAperto(vat, margin);
        RevisioneIvaService service = service(documents, vat, margin);
        Map<String, Object> preview = service.anteprimaConfermaMassiva(
            new RevisioneIvaMassivaRequest(DAL, AL, List.of(41L)));
        String token = (String) preview.get("previewToken");
        d.setDatiEstratti(d.getDatiEstratti().replace("\"imponibile\":\"122\"", "\"imponibile\":\"123\""));
        assertThrows(ResponseStatusException.class, () -> service.confermaMassiva(
            new RevisioneIvaMassivaRequest(DAL, AL, List.of(41L), token, "batch-stale-1")));
        verify(documents, never()).save(any());
    }


    @Test
    void N5NonEleggibileSeConfigurazioneGlobaleManca() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        ConfigurazioneIvaRepository configRepository = mock(ConfigurazioneIvaRepository.class);
        AutoRepository autoRepository = mock(AutoRepository.class);
        when(autoRepository.existsById(anyLong())).thenReturn(true);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti(snapshotConQuadratura("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA","tipoDocumento":"TD01","versioneParserIva":2},
             "prevalidazioneMargineN5":{"ammessaAlMargine":true,"veicoloId":"41","aliquotaMargine":"22",
               "motivo":"Fascicolo verificato","tipologiaCedente":"PRIVATO","provenienzaVerificata":true,
               "mancataDetrazioneDocumentata":true,"riferimentoProva":"Fascicolo #41"},
             "riepiloghiIva":[{"aliquotaIva":"0","natura":"N5","imponibile":"122","imposta":"0","esigibilitaIva":"I"}]}
            """));
        when(documents.findById(41L)).thenReturn(Optional.of(d));
        when(configRepository.findById(1L)).thenReturn(Optional.empty());
        RevisioneIvaService service = new RevisioneIvaService(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class),
            new ObjectMapper(), mock(MargineGlobaleSimulator.class), autoRepository, configRepository);
        Map<String, Object> detail = service.dettaglio(41L);
        assertEquals(false, detail.get("eleggibileMassiva"));
        assertTrue(((List<?>) detail.get("eccezioniEleggibilita"))
            .contains(ValutazioneEleggibilitaIva.Motivo.METODO_MARGINE_NON_CONFERMATO.name()));
    }


    @Test
    void previewErianalisiDiCinquantaSnapshotClassificaRumoreTecnicoEIdempotenza() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        List<DocumentoAmministrativo> synthetic = new java.util.ArrayList<>();
        for (long id = 1000; id < 1050; id++) {
            DocumentoAmministrativo d = document();
            d.setId(id);
            d.setDatiEstratti(snapshotRiepiloghiRiordinatiParserV2());
            synthetic.add(d);
        }
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), eq(PageRequest.of(0, 25))))
            .thenReturn(new PageImpl<>(synthetic.subList(0, 25), PageRequest.of(0, 25), 50));
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), eq(PageRequest.of(1, 25))))
            .thenReturn(new PageImpl<>(synthetic.subList(25, 50), PageRequest.of(1, 25), 50));
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));

        Map<String, Object> preview = service.anteprimaRianalisiSnapshot(DAL, AL);
        assertEquals(50, preview.get("analizzati"));
        assertEquals(50, preview.get("stale"));
        assertEquals(50, preview.get("snapshotParserObsoleti"));
        assertEquals(50, preview.get("snapshotObsoleti"));
        assertEquals(0, preview.get("differenzeReali"));
        assertEquals(0, preview.get("differenze"));
        assertEquals(50, preview.get("rumoreTecnicoOrdinamentoFormatoDefault"));
        assertEquals(50, preview.get("rumoreTecnico"));
        assertEquals(50, preview.get("hashMancantiODiversi"));
        assertEquals(50, preview.get("documentiDaAggiornare"));
        assertEquals(50, preview.get("snapshotDaAggiornare"));
        assertEquals(50, preview.get("aggiornamentiTecnici"));
        verify(documents, never()).save(any());

        Map<String, Object> first = service.rianalizzaSnapshot(DAL, AL);
        assertEquals(50, first.get("rianalizzati"));
        assertEquals(0, first.get("stale"));
        Map<String, Object> second = service.rianalizzaSnapshot(DAL, AL);
        assertEquals(50, second.get("invariati"));
        assertEquals(0, second.get("corretti"));
        verify(documents, times(50)).save(any());
    }

    @Test
    void previewEsponeUnaSolaQuadraturaNonCoerenteConCodiciAggregatiSenzaDatiPersonali() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo coerente = document();
        coerente.setId(2001L);
        coerente.setDatiEstratti(snapshotRiepiloghiRiordinatiParserV2());
        DocumentoAmministrativo nonCoerente = document();
        nonCoerente.setId(2002L);
        nonCoerente.setDatiEstratti(snapshotRiepiloghiRiordinatiParserV2().replace("\"172.00\"", "\"999.00\""));
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(coerente, nonCoerente), PageRequest.of(0, 25), 2));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));

        Map<String, Object> preview = service.anteprimaRianalisiSnapshot(DAL, AL);

        assertEquals(2, preview.get("analizzati"));
        assertEquals(1, preview.get("quadratureCoerenti"));
        assertEquals(1, preview.get("quadratureNonCoerenti"));
        assertEquals(true, preview.get("diagnosticaSenzaDatiPersonali"));
        @SuppressWarnings("unchecked")
        Map<String, Integer> codes = (Map<String, Integer>) preview.get("codiciAnomaliaAggregati");
        assertEquals(1, codes.get("TOTALE_DOCUMENTO_NON_RICONCILIATO"));
        verify(documents, never()).save(any());
    }

    private String snapshotRiepiloghiRiordinatiParserV2() {
        return """
            {
              "campiDocumento": {
                "versioneParserIva": 2,
                "importoTotaleDocumento": "172.00",
                "datiGeneraliCompleti": {"DatiGeneraliDocumento": {}},
                "datiBeniServiziCompleti": {
                  "DatiRiepilogo": [
                    {"AliquotaIVA":"22.00","ImponibileImporto":"100.00","Imposta":"22.00","EsigibilitaIVA":"I"},
                    {"AliquotaIVA":"0.00","Natura":"N4","ImponibileImporto":"50.00","Imposta":"0.00","EsigibilitaIVA":"I"}
                  ],
                  "DettaglioLinee": [
                    {"NumeroLinea":"1","PrezzoTotale":"100.00","AliquotaIVA":"22.00"},
                    {"NumeroLinea":"2","PrezzoTotale":"50.00","AliquotaIVA":"0.00","Natura":"N4"}
                  ]
                }
              },
              "riepiloghiIva": [
                {"aliquotaIva":"0","natura":"N4","imponibile":"50","imposta":"0","esigibilitaIva":"I"},
                {"aliquotaIva":"22.0","imponibile":"100.0","imposta":"22","esigibilitaIva":"I"}
              ]
            }
            """;
    }


    @Test
    void rianalisiSnapshotAttribuisceLaCassaAlGruppoIvaSenzaDuplicarla() throws Exception {
        var service = service(mock(DocumentoAmministrativoRepository.class),
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));
        ObjectMapper mapper = new ObjectMapper();
        var fields = mapper.createObjectNode();
        fields.put("importoTotaleDocumento", "1388.74");
        fields.set("datiGeneraliCompleti", mapper.readTree("""
            {"DatiGeneraliDocumento":{"DatiCassaPrevidenziale":{
              "AliquotaIVA":"22.00","ImportoContributoCassa":"42.00"
            }}}
            """));
        var summaries = (com.fasterxml.jackson.databind.node.ArrayNode) mapper.readTree("""
            [{"aliquotaIva":"22.00","natura":null,"imponibile":"1092.00","imposta":"240.24"},
             {"aliquotaIva":"0.00","natura":"N1","imponibile":"56.50","imposta":"0.00"}]
            """);
        var lines = (com.fasterxml.jackson.databind.node.ArrayNode) mapper.readTree("""
            [{"aliquotaIva":"22.00","natura":null,"prezzoTotale":"1050.00"},
             {"aliquotaIva":"0.00","natura":"N1","prezzoTotale":"56.50"}]
            """);
        var method = RevisioneIvaService.class.getDeclaredMethod("quadraturaSnapshot",
            JsonNode.class, JsonNode.class, JsonNode.class);
        method.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, Object> q = (Map<String, Object>) method.invoke(service, fields, summaries, lines);
        assertEquals(true, q.get("coerente"));
        assertEquals(new BigDecimal("42.00"), q.get("cassaEsplicita"));
        assertEquals(new BigDecimal("1388.74"), q.get("totaleCalcolato"));

        var includedLines = (com.fasterxml.jackson.databind.node.ArrayNode) mapper.readTree("""
            [{"aliquotaIva":"22.00","natura":null,"prezzoTotale":"1092.00"},
             {"aliquotaIva":"0.00","natura":"N1","prezzoTotale":"56.50"}]
            """);
        @SuppressWarnings("unchecked")
        Map<String, Object> included = (Map<String, Object>) method.invoke(service, fields, summaries, includedLines);
        assertEquals(true, included.get("coerente"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> groups = (List<Map<String, Object>>) included.get("gruppi");
        Map<String, Object> group = groups.stream().filter(g -> "22|NATURA_ASSENTE".equals(g.get("chiave"))).findFirst().orElseThrow();
        assertEquals(true, group.get("cassaPrevidenzialeGiaInclusaNelleRighe"));
        assertEquals(new BigDecimal("0.00"), group.get("cassaPrevidenzialeDaAggiungere"));
    }

    @Test
    void riconciliaSnapshotLegacyDaXmlCanonicoEIdempotente() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti(snapshotRiepiloghiRiordinatiParserV2());
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));
        var method = RevisioneIvaService.class.getDeclaredMethod("riconciliaSnapshotLegacy", DocumentoAmministrativo.class);
        method.setAccessible(true);

        method.invoke(service, d);
        JsonNode refreshed = new ObjectMapper().readTree(d.getDatiEstratti());
        assertEquals(4, refreshed.path("campiDocumento").path("versioneParserIva").asInt());
        assertEquals(4, refreshed.path("rianalisiSnapshotVersione").asInt());
        assertTrue(refreshed.path("campiDocumento").path("hashRiepiloghiIva").asText().matches("[0-9a-f]{64}"));
        assertEquals(1, refreshed.path("auditRiconciliazioneLegacy").path("eventi").size());

        method.invoke(service, d);
        JsonNode repeated = new ObjectMapper().readTree(d.getDatiEstratti());
        assertEquals(1, repeated.path("auditRiconciliazioneLegacy").path("eventi").size());
        verify(documents, times(1)).save(any());
    }

    @Test
    void riconciliaSnapshotLegacyBloccaDifferenzaFiscaleReale() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti(snapshotRiepiloghiRiordinatiParserV2()
            .replace("\"imponibile\":\"50\"", "\"imponibile\":\"55\""));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));
        var method = RevisioneIvaService.class.getDeclaredMethod("riconciliaSnapshotLegacy", DocumentoAmministrativo.class);
        method.setAccessible(true);

        var error = assertThrows(java.lang.reflect.InvocationTargetException.class, () -> method.invoke(service, d));
        assertInstanceOf(ResponseStatusException.class, error.getCause());
        assertTrue(error.getCause().getMessage().contains("ANALISI_IVA_DATI_MODIFICATI"));
        assertTrue(error.getCause().getMessage().contains("hashSnapshot="));
        assertTrue(error.getCause().getMessage().contains("hashCanonico="));
        assertTrue(error.getCause().getMessage().contains("versioneParser="));
        assertTrue(error.getCause().getMessage().contains("rianalizzare il documento"));
        verify(documents, never()).save(any());
    }

    @Test
    void dettaglioRiconciliaSnapshotLegacyEIlSalvataggioBozzaSuccessivoNonRichiedeRianalisi() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti(snapshotRiepiloghiRiordinatiParserV2());
        when(documents.findById(41L)).thenReturn(Optional.of(d));
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));

        Map<String, Object> detail = service.dettaglio(41L);

        assertNotNull(detail.get("righe"));
        JsonNode persisted = new ObjectMapper().readTree(d.getDatiEstratti());
        assertEquals(4, persisted.path("campiDocumento").path("versioneParserIva").asInt());
        assertEquals(1, persisted.path("auditRiconciliazioneLegacy").path("eventi").size());
        // Il salvataggio della bozza/nota nella UI opera sul documento già riconciliato
        // restituito da questo endpoint; non deve essere necessario un reimport.
        verify(documents, times(1)).save(d);
    }

    @Test
    void riconciliaSnapshotLegacySupportaNamespaceXmlPrefissato() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = document();
        String prefixed = snapshotRiepiloghiRiordinatiParserV2()
            .replace("\"DatiRiepilogo\"", "\"ns2:DatiRiepilogo\"")
            .replace("\"DettaglioLinee\"", "\"ns2:DettaglioLinee\"")
            .replace("\"AliquotaIVA\"", "\"ns2:AliquotaIVA\"")
            .replace("\"Natura\"", "\"ns2:Natura\"")
            .replace("\"ImponibileImporto\"", "\"ns2:ImponibileImporto\"")
            .replace("\"Imposta\"", "\"ns2:Imposta\"")
            .replace("\"EsigibilitaIVA\"", "\"ns2:EsigibilitaIVA\"")
            .replace("\"NumeroLinea\"", "\"ns2:NumeroLinea\"")
            .replace("\"PrezzoTotale\"", "\"ns2:PrezzoTotale\"");
        d.setDatiEstratti(prefixed);
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));
        var method = RevisioneIvaService.class.getDeclaredMethod("riconciliaSnapshotLegacy", DocumentoAmministrativo.class);
        method.setAccessible(true);

        method.invoke(service, d);

        JsonNode persisted = new ObjectMapper().readTree(d.getDatiEstratti());
        assertEquals(4, persisted.path("campiDocumento").path("versioneParserIva").asInt());
        assertEquals(2, persisted.path("riepiloghiIva").size());
        assertEquals(1, persisted.path("auditRiconciliazioneLegacy").path("eventi").size());
    }


    private String snapshotLegacyUnaRigaOrdinaria() {
        return """
            {
              "campiDocumento": {
                "versioneParserIva": 2,
                "importoTotaleDocumento": "122.00",
                "datiGeneraliCompleti": {"DatiGeneraliDocumento": {}},
                "datiBeniServiziCompleti": {
                  "DatiRiepilogo": [
                    {"AliquotaIVA":"22.00","ImponibileImporto":"100.00","Imposta":"22.00","EsigibilitaIVA":"I"}
                  ],
                  "DettaglioLinee": [
                    {"NumeroLinea":"1","PrezzoTotale":"100.00","AliquotaIVA":"22.00"}
                  ]
                }
              },
              "riepiloghiIva": [
                {"aliquotaIva":"22.00","imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}
              ]
            }
            """;
    }

    @Test
    void confermaRevisioneRiconciliaLegacyPrimaDiValidareERegistraUnaSolaRevisione() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setDatiEstratti(snapshotLegacyUnaRigaOrdinaria());
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        periodoAperto(vatPeriods, marginPeriods);

        RevisioneIvaService service = service(documents, vatPeriods, marginPeriods);
        service.conferma(41L, venditaOrdinaria());

        JsonNode persisted = new ObjectMapper().readTree(d.getDatiEstratti());
        assertEquals(4, persisted.path("campiDocumento").path("versioneParserIva").asInt());
        assertEquals("CONFERMATA_STAGING", persisted.path("revisioneIva").path("stato").asText());
        assertEquals(1, persisted.path("auditRiconciliazioneLegacy").path("eventi").size());
        assertEquals(1, persisted.path("auditRevisioneIva").size());
        verify(documents, times(2)).save(d);
    }


    @Test
    void manualInvoiceSnapshotIsNotStaleAndHasConsistentReviewRows() {
        DocumentoAmministrativo d = new DocumentoAmministrativo();
        d.setId(901L);
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setDataDocumento(DAL);
        d.setImponibile(new BigDecimal("100.00"));
        d.setImposta(new BigDecimal("22.00"));
        d.setTotale(new BigDecimal("122.00"));
        var supplier = new com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa();
        supplier.setId(9L);
        supplier.setDenominazione("Fornitore sintetico");
        supplier.setRuolo(com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa.Ruolo.FORNITORE);
        d.setAnagrafica(supplier);
        d.setDatiEstratti("""
            {"origineRiepiloghiIva":"INSERIMENTO_MANUALE","direzioneManuale":"ACQUISTO",
             "tipoDocumentoXmlManuale":"TD01",
             "riepiloghiIvaManuali":[{"numeroRiga":1,"aliquotaIva":"22.00","natura":null,
               "imponibile":"100.00","imposta":"22.00"}],
             "campiDocumento":{"quadraturaIva":{"coerente":true,"statoRianalisi":"INSERIMENTO_MANUALE",
               "totaleCalcolato":"122.00","totaleDichiarato":"122.00","differenzaTotale":"0.00",
               "tolleranzaDocumentata":"0.02","gruppi":[],"anomalie":[]}}}
            """);
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        when(documents.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(d), PageRequest.of(0, 5), 1));
        when(documents.findAllByDataDocumentoBetweenAndStatoNotAndDatiEstrattiIsNullOrderByDataDocumentoAscIdAsc(
            eq(DAL), eq(AL), eq(DocumentoAmministrativo.Stato.ARCHIVIATO))).thenReturn(List.of());
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));

        Map<String, Object> result = service.elenco(DAL, AL);
        @SuppressWarnings("unchecked")
        Map<String, Object> item = ((List<Map<String, Object>>) result.get("documenti")).get(0);
        assertEquals(false, item.get("snapshotStale"));
        assertEquals("COERENTE", item.get("statoQuadratura"));
        assertEquals(1, item.get("conteggioRigheDettaglio"));
        assertEquals(0, item.get("differenzaConteggioDettaglioRiepilogo"));
        assertEquals(1, ((List<?>) item.get("righe")).size());
    }

}
