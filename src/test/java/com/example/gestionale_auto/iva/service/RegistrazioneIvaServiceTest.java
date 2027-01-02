package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import com.example.gestionale_auto.iva.model.RigaRegistrazioneIva;
import com.example.gestionale_auto.iva.dto.AggiornaRegistrazioneIvaRequest;
import com.example.gestionale_auto.iva.dto.CreaRegistrazioneIvaManualeRequest;
import com.example.gestionale_auto.iva.model.TrattamentoRigaIva;
import com.example.gestionale_auto.iva.dto.RigaRegistrazioneIvaRequest;
import com.example.gestionale_auto.iva.repository.EventoRegistrazioneIvaRepository;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;
import com.example.gestionale_auto.iva.model.StatoLiquidazionePeriodicaIva;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import com.example.gestionale_auto.iva.repository.LiquidazionePeriodicaIvaRepository;
import com.example.gestionale_auto.iva.repository.OperazioneMargineIvaRepository;
import com.example.gestionale_auto.iva.repository.MovimentoF24Repository;
import com.example.gestionale_auto.iva.repository.LiquidazioneMargineGlobaleRepository;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RegistrazioneIvaServiceTest {
    private DocumentoAmministrativoRepository documenti;
    private RegistrazioneIvaRepository registrazioni;
    private EventoRegistrazioneIvaRepository eventi;
    private LiquidazionePeriodicaIvaRepository liquidazioniPeriodiche;
    private OperazioneMargineIvaRepository operazioniMargine;
    private MovimentoF24Repository movimentiF24;
    private PrimaNotaRepository primeNote;
    private LiquidazioneMargineGlobaleRepository liquidazioniMargine;
    private RegistrazioneIvaService service;

    @BeforeEach
    void setUp() {
        documenti = mock(DocumentoAmministrativoRepository.class);
        registrazioni = mock(RegistrazioneIvaRepository.class);
        eventi = mock(EventoRegistrazioneIvaRepository.class);
        liquidazioniPeriodiche = mock(LiquidazionePeriodicaIvaRepository.class);
        operazioniMargine = mock(OperazioneMargineIvaRepository.class);
        movimentiF24 = mock(MovimentoF24Repository.class);
        primeNote = mock(PrimaNotaRepository.class);
        liquidazioniMargine = mock(LiquidazioneMargineGlobaleRepository.class);
        service = new RegistrazioneIvaService(documenti, registrazioni, new ObjectMapper(), eventi,
            liquidazioniPeriodiche, operazioniMargine, movimentiF24, primeNote, liquidazioniMargine);
    }

    @Test
    void annullaRegistrazioneDaVerificareConservandoAuditEStatoLogico() throws Exception {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(501L);
        documento.setDatiEstratti("{\"revisioneIva\":{\"stato\":\"CONFERMATA_STAGING\"},\"auditRevisioneIva\":[{\"azione\":\"CONFERMA\"}]}");
        RegistrazioneIva registrazione = new RegistrazioneIva();
        registrazione.setId(50L);
        registrazione.setDocumento(documento);
        registrazione.setDataRegistrazione(LocalDate.of(2026, 11, 12));
        registrazione.setStato(StatoRegistrazioneIva.DA_VERIFICARE);
        when(registrazioni.findByIdForUpdate(50L)).thenReturn(Optional.of(registrazione));
        when(registrazioni.save(any(RegistrazioneIva.class))).thenAnswer(invocation -> invocation.getArgument(0));
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("operatore-test", "n/a", java.util.List.of()));
        try {
            var response = service.annulla(50L, "Registrazione duplicata non validata");
            assertEquals(StatoRegistrazioneIva.ANNULLATA, response.stato());
            org.mockito.ArgumentCaptor<com.example.gestionale_auto.iva.model.EventoRegistrazioneIva> captor =
                org.mockito.ArgumentCaptor.forClass(com.example.gestionale_auto.iva.model.EventoRegistrazioneIva.class);
            verify(eventi).save(captor.capture());
            assertEquals(com.example.gestionale_auto.iva.model.EventoRegistrazioneIva.Tipo.ANNULLAMENTO, captor.getValue().getTipo());
            assertEquals("operatore-test", captor.getValue().getUtente());
            assertTrue(captor.getValue().getDatiPrecedenti().contains("DA_VERIFICARE"));
            assertTrue(captor.getValue().getDatiSuccessivi().contains("ANNULLATA"));
            JsonNode snapshot = new ObjectMapper().readTree(documento.getDatiEstratti());
            assertEquals("ANNULLATA_STAGING", snapshot.path("revisioneIva").path("stato").asText());
            assertEquals(1, snapshot.path("auditRevisioneIva").size());
            assertEquals("ANNULLAMENTO", snapshot.path("auditRegistrazioneIva").get(0).path("azione").asText());
            verify(documenti).save(documento);
        } finally { SecurityContextHolder.clearContext(); }
    }

    @Test
    void stornoAggiornaSnapshotSenzaCancellareAuditDiConferma() throws Exception {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(503L);
        documento.setDatiEstratti("{\"revisioneIva\":{\"stato\":\"CONFERMATA_STAGING\"},\"auditRevisioneIva\":[{\"azione\":\"CONFERMA\"}]}");
        RegistrazioneIva registrazione = new RegistrazioneIva();
        registrazione.setId(53L);
        registrazione.setDocumento(documento);
        registrazione.setDataRegistrazione(LocalDate.of(2026, 11, 12));
        registrazione.setStato(StatoRegistrazioneIva.VALIDATA);
        when(registrazioni.findByIdForUpdate(53L)).thenReturn(Optional.of(registrazione));
        when(registrazioni.save(any(RegistrazioneIva.class))).thenAnswer(invocation -> invocation.getArgument(0));
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("operatore-test", "n/a", java.util.List.of()));
        try {
            var response = service.storna(53L, "Storno protocollo errato");
            assertEquals(StatoRegistrazioneIva.STORNATA, response.stato());
            JsonNode snapshot = new ObjectMapper().readTree(documento.getDatiEstratti());
            assertEquals("STORNATA_STAGING", snapshot.path("revisioneIva").path("stato").asText());
            assertEquals(1, snapshot.path("auditRevisioneIva").size());
            JsonNode audit = snapshot.path("auditRegistrazioneIva").get(0);
            assertEquals(53L, audit.path("registrazioneIvaId").asLong());
            assertEquals("STORNO", audit.path("azione").asText());
            assertEquals("Storno protocollo errato", audit.path("motivo").asText());
            verify(documenti).save(documento);
            verify(eventi).save(any());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void annullamentoRichiedeMotivoPrimaDiLeggereLaRegistrazione() {
        assertThrows(ResponseStatusException.class, () -> service.annulla(50L, "  "));
        verify(registrazioni, never()).findById(any());
        verify(registrazioni, never()).save(any());
    }

    @Test
    void annullamentoBloccatoDaLiquidazioneConfermata() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(502L);
        RegistrazioneIva registrazione = new RegistrazioneIva();
        registrazione.setId(51L);
        registrazione.setDocumento(documento);
        registrazione.setDataRegistrazione(LocalDate.of(2026, 11, 12));
        registrazione.setStato(StatoRegistrazioneIva.DA_VERIFICARE);
        when(registrazioni.findByIdForUpdate(51L)).thenReturn(Optional.of(registrazione));
        when(liquidazioniPeriodiche.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
            StatoLiquidazionePeriodicaIva.CONFERMATA, registrazione.getDataRegistrazione(), registrazione.getDataRegistrazione()))
            .thenReturn(true);
        assertThrows(ResponseStatusException.class, () -> service.annulla(51L, "Test blocco"));
        verify(registrazioni, never()).save(any());
    }

    @Test
    void persistePercentualeDetraibilitaParzialeModificataNellaRigaIva() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(432L);
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setDataDocumento(LocalDate.of(2026, 12, 10));
        documento.setValuta("EUR");
        when(documenti.findById(432L)).thenReturn(Optional.of(documento));
        when(registrazioni.findByDocumentoId(432L)).thenReturn(Optional.empty());
        when(registrazioni.save(any(RegistrazioneIva.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
        when(liquidazioniPeriodiche.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
            StatoLiquidazionePeriodicaIva.CONFERMATA, documento.getDataDocumento(), documento.getDataDocumento()))
            .thenReturn(false);

        var request = new CreaRegistrazioneIvaManualeRequest(documento.getDataDocumento(),
            RegistrazioneIva.Direzione.ACQUISTO, "TD01",
            java.util.List.of(new RigaRegistrazioneIvaRequest(null, 1, new java.math.BigDecimal("22.00"),
                null, new java.math.BigDecimal("200.00"), new java.math.BigDecimal("44.00"),
                "I", null, TrattamentoRigaIva.ORDINARIO, new java.math.BigDecimal("37.50"))),
            "Detraibilità parziale verificata su documento sintetico");

        var response = service.creaBozzaManuale(432L, request);

        assertEquals(new java.math.BigDecimal("37.50"), response.righe().get(0).percentualeDetraibilita());
        assertEquals(new java.math.BigDecimal("200.00"), response.righe().get(0).imponibile());
        assertEquals(StatoRegistrazioneIva.DA_VERIFICARE, response.stato());
        verify(registrazioni).save(any(RegistrazioneIva.class));
    }

    @Test
    void bloccaPercentualeDetraibilitaOltreCentoSenzaPersistenza() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(433L);
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setDataDocumento(LocalDate.of(2026, 12, 10));
        when(documenti.findById(433L)).thenReturn(Optional.of(documento));
        when(registrazioni.findByDocumentoId(433L)).thenReturn(Optional.empty());
        var request = new CreaRegistrazioneIvaManualeRequest(documento.getDataDocumento(),
            RegistrazioneIva.Direzione.ACQUISTO, "TD01",
            java.util.List.of(new RigaRegistrazioneIvaRequest(null, 1, new java.math.BigDecimal("22.00"),
                null, new java.math.BigDecimal("200.00"), new java.math.BigDecimal("44.00"),
                "I", null, TrattamentoRigaIva.ORDINARIO, new java.math.BigDecimal("100.01"))),
            "Percentuale volutamente non valida");

        assertThrows(ResponseStatusException.class, () -> service.creaBozzaManuale(433L, request));
        verify(registrazioni, never()).save(any(RegistrazioneIva.class));
    }

    @Test
    void creaBozzaConservandoIValoriDeiRiepiloghiSenzaCalcolareImposte() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(41L);
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setNumeroDocumento("FT-15");
        documento.setDataDocumento(LocalDate.of(2026, 12, 10));
        documento.setDatiEstratti("""
            {
              "campiDocumento": {
                "tipoDocumento": "TD01",
                "direzioneSuggerita": "VENDITA"
              },
              "direzioneConfermata": "ACQUISTO",
              "riepiloghiIva": [
                {
                  "aliquotaIva": "22.00",
                  "imponibile": "1000.00",
                  "imposta": "220.00",
                  "esigibilitaIva": "I"
                },
                {
                  "aliquotaIva": "0.00",
                  "natura": "N5",
                  "imponibile": "300.00",
                  "imposta": "0.00"
                }
              ]
            }
            """);
        when(documenti.findById(41L)).thenReturn(Optional.of(documento));
        when(registrazioni.findByDocumentoId(41L)).thenReturn(Optional.empty());
        when(registrazioni.save(any(RegistrazioneIva.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.creaBozzaDaDocumento(41L);

        assertEquals(RegistrazioneIva.Direzione.ACQUISTO, response.direzione());
        assertEquals("TD01", response.tipoDocumentoXml());
        assertEquals(StatoRegistrazioneIva.DA_VERIFICARE, response.stato());
        assertEquals(2, response.righe().size());
        assertEquals("1000.00", response.righe().get(0).imponibile().toPlainString());
        assertEquals("220.00", response.righe().get(0).imposta().toPlainString());
        assertEquals("N5", response.righe().get(1).natura());
        assertNotNull(response.righe().get(1).datiOriginali());
        verify(registrazioni).save(any(RegistrazioneIva.class));
    }

    @Test
    void creaBozzaPropagaClassificazioneEsplicitaDallaRevisionePerOgniRiepilogo() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(42L);
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setDataDocumento(LocalDate.of(2026, 12, 10));
        documento.setDatiEstratti("""
            {
              "campiDocumento":{"tipoDocumento":"TD01"},
              "direzioneConfermata":"ACQUISTO",
              "riepiloghiIva":[
                {"aliquotaIva":"22.00","imponibile":"100.00","imposta":"22.00"},
                {"aliquotaIva":"10.00","imponibile":"50.00","imposta":"5.00"}
              ],
              "revisioneIva":{
                "stato":"CONFERMATA_STAGING",
                "direzione":"ACQUISTO",
                "righe":[
                  {"numeroRiga":1,"trattamento":"ORDINARIO","classificazione":"SPESA_DETRAIBILE","percentualeDetraibilita":100},
                  {"numeroRiga":2,"trattamento":"ORDINARIO","classificazione":"SPESA_INDETRAIBILE","percentualeDetraibilita":0}
                ]
              }
            }
            """);
        when(documenti.findById(42L)).thenReturn(Optional.of(documento));
        when(registrazioni.findByDocumentoId(42L)).thenReturn(Optional.empty());
        when(registrazioni.save(any(RegistrazioneIva.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.creaBozzaDaDocumento(42L);

        assertEquals(2, response.righe().size());
        assertEquals(com.example.gestionale_auto.iva.model.TrattamentoRigaIva.ORDINARIO,
            response.righe().get(0).trattamento());
        assertEquals(new java.math.BigDecimal("100"), response.righe().get(0).percentualeDetraibilita());
        assertEquals(com.example.gestionale_auto.iva.model.TrattamentoRigaIva.ORDINARIO,
            response.righe().get(1).trattamento());
        assertEquals(new java.math.BigDecimal("0"), response.righe().get(1).percentualeDetraibilita());
    }

    @Test
    void confermaEsplicitaSingolaValidaXmlConRiepiloghiSenzaAbilitareGateAggregato() throws Exception {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(71L);
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setNumeroDocumento("FT-XML-71");
        documento.setDataDocumento(LocalDate.of(2026, 12, 10));
        documento.setDatiEstratti("""
            {
              "campiDocumento":{"tipoDocumento":"TD01"},
              "riepiloghiIva":[{"aliquotaIva":"22.00","imponibile":"100.00","imposta":"22.00"}],
              "revisioneIva":{"stato":"CONFERMATA_STAGING","direzione":"ACQUISTO"}
            }
            """);

        RegistrazioneIva registrazione = new RegistrazioneIva();
        registrazione.setId(71L);
        registrazione.setDocumento(documento);
        registrazione.setTipoDocumentoXml("TD01");
        registrazione.setDataRegistrazione(LocalDate.of(2026, 12, 10));
        registrazione.setDirezione(RegistrazioneIva.Direzione.ACQUISTO);
        registrazione.setStato(StatoRegistrazioneIva.DA_VERIFICARE);
        RigaRegistrazioneIva riga = new RigaRegistrazioneIva();
        riga.setId(711L);
        riga.setNumeroRiga(1);
        riga.setAliquotaIva(new java.math.BigDecimal("22.00"));
        riga.setTrattamento(com.example.gestionale_auto.iva.model.TrattamentoRigaIva.ORDINARIO);
        riga.setPercentualeDetraibilita(new java.math.BigDecimal("100.00"));
        riga.setImponibile(new java.math.BigDecimal("100.00"));
        riga.setImposta(new java.math.BigDecimal("22.00"));
        registrazione.aggiungiRiga(riga);

        when(registrazioni.findById(71L)).thenReturn(Optional.of(registrazione));
        when(documenti.findByIdForUpdate(71L)).thenReturn(Optional.of(documento));
        ApprovazioneAggregataIvaService approvazioneAggregata = mock(ApprovazioneAggregataIvaService.class);
        when(approvazioneAggregata.documentoApprovato(documento)).thenReturn(false);
        var aggregateField = RegistrazioneIvaService.class.getDeclaredField("approvazioneAggregataIvaService");
        aggregateField.setAccessible(true);
        aggregateField.set(service, approvazioneAggregata);
        when(documenti.save(any(DocumentoAmministrativo.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(registrazioni.save(any(RegistrazioneIva.class))).thenAnswer(invocation -> invocation.getArgument(0));
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("revisore-fiscale", "n/a", java.util.List.of()));
        try {
            // Il percorso generico resta protetto quando il gate aggregato non è approvato.
            assertThrows(ResponseStatusException.class, () -> service.valida(71L, "validazione generica"));
            verify(registrazioni, never()).save(any(RegistrazioneIva.class));

            var response = service.validaDaConfermaSingola(71L, "Conferma esplicita fattura FT-XML-71");

            assertEquals(StatoRegistrazioneIva.VALIDATA, response.stato());
            JsonNode saved = new ObjectMapper().readTree(documento.getDatiEstratti());
            JsonNode audit = saved.path("auditConfermeIvaSingole").get(0);
            assertEquals("revisore-fiscale", audit.path("utente").asText());
            assertEquals("APPROVAZIONE_FISCALE_SINGOLA", audit.path("decisione").asText());
            assertEquals(64, audit.path("snapshotHash").asText().length());
            assertFalse(audit.path("istante").asText().isBlank());
            verify(eventi).save(any());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void validaSoloDopoCheTuttiIDatiSonoCompleti() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(70L);
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setNumeroDocumento("FT-70");
        documento.setDataDocumento(LocalDate.of(2026, 12, 10));
        RegistrazioneIva registrazione = new RegistrazioneIva();
        registrazione.setDocumento(documento);
        registrazione.setId(7L);
        registrazione.setDataRegistrazione(LocalDate.of(2026, 12, 10));
        registrazione.setDirezione(RegistrazioneIva.Direzione.ACQUISTO);
        registrazione.setStato(StatoRegistrazioneIva.DA_VERIFICARE);
        RigaRegistrazioneIva riga = new RigaRegistrazioneIva();
        riga.setId(11L);
        riga.setNumeroRiga(1);
        riga.setAliquotaIva(new java.math.BigDecimal("22.00"));
        riga.setTrattamento(com.example.gestionale_auto.iva.model.TrattamentoRigaIva.ORDINARIO);
        riga.setPercentualeDetraibilita(new java.math.BigDecimal("100.00"));
        riga.setImponibile(new java.math.BigDecimal("100.00"));
        riga.setImposta(new java.math.BigDecimal("22.00"));
        registrazione.aggiungiRiga(riga);
        when(registrazioni.findById(7L)).thenReturn(Optional.of(registrazione));
        when(documenti.findByIdForUpdate(70L)).thenReturn(Optional.of(documento));
        when(registrazioni.save(any(RegistrazioneIva.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.valida(7L, "Controllo fattura originale");

        assertEquals(StatoRegistrazioneIva.VALIDATA, response.stato());
        verify(eventi).save(any());
    }

    @Test
    void nonValidaUnaRegistrazioneConAliquotaONaturaMancante() {
        RegistrazioneIva registrazione = new RegistrazioneIva();
        registrazione.setId(8L);
        registrazione.setDataRegistrazione(LocalDate.of(2026, 12, 10));
        registrazione.setDirezione(RegistrazioneIva.Direzione.VENDITA);
        registrazione.setStato(StatoRegistrazioneIva.DA_VERIFICARE);
        RigaRegistrazioneIva riga = new RigaRegistrazioneIva();
        riga.setNumeroRiga(1);
        riga.setImponibile(new java.math.BigDecimal("100.00"));
        riga.setImposta(java.math.BigDecimal.ZERO);
        registrazione.aggiungiRiga(riga);
        when(registrazioni.findById(8L)).thenReturn(Optional.of(registrazione));

        assertThrows(ResponseStatusException.class, () -> service.valida(8L, null));
        verify(registrazioni, never()).save(any());
    }


    @Test
    void impedisceLaRiaperturaDiUnaRegistrazioneInPeriodoConfermato() {
        RegistrazioneIva registrazione = new RegistrazioneIva();
        registrazione.setId(99L);
        registrazione.setDataRegistrazione(LocalDate.of(2026, 12, 10));
        registrazione.setStato(StatoRegistrazioneIva.VALIDATA);
        when(registrazioni.findById(99L)).thenReturn(Optional.of(registrazione));
        when(liquidazioniPeriodiche.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
            StatoLiquidazionePeriodicaIva.CONFERMATA, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 10)))
            .thenReturn(true);

        assertThrows(ResponseStatusException.class, () -> service.riapri(99L, "Correzione"));
        verify(registrazioni, never()).save(any());
    }

    @Test
    void riaperturaRichiedeMotivoNonVuoto() {
        assertThrows(ResponseStatusException.class, () -> service.riapri(99L, "  "));
        verify(registrazioni, never()).findById(any());
        verify(registrazioni, never()).save(any());
        verify(eventi, never()).save(any());
    }

    @Test
    void riaperturaSalvaMotivoUtenteDataESnapshotPrimaEDopo() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(101L);
        RegistrazioneIva registrazione = new RegistrazioneIva();
        registrazione.setId(100L);
        registrazione.setDocumento(documento);
        registrazione.setDataRegistrazione(LocalDate.of(2026, 11, 15));
        registrazione.setStato(StatoRegistrazioneIva.VALIDATA);
        when(registrazioni.findById(100L)).thenReturn(Optional.of(registrazione));
        when(registrazioni.save(any(RegistrazioneIva.class))).thenAnswer(invocation -> invocation.getArgument(0));
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("operatore-test", "n/a", java.util.List.of()));
        try {
            var response = service.riapri(100L, "Correzione aliquota da documento originale");
            assertEquals(StatoRegistrazioneIva.DA_VERIFICARE, response.stato());
            org.mockito.ArgumentCaptor<com.example.gestionale_auto.iva.model.EventoRegistrazioneIva> captor =
                org.mockito.ArgumentCaptor.forClass(com.example.gestionale_auto.iva.model.EventoRegistrazioneIva.class);
            verify(eventi).save(captor.capture());
            var evento = captor.getValue();
            assertEquals(com.example.gestionale_auto.iva.model.EventoRegistrazioneIva.Tipo.RIAPERTURA, evento.getTipo());
            assertEquals("operatore-test", evento.getUtente());
            assertEquals("Correzione aliquota da documento originale", evento.getMotivo());
            assertTrue(evento.getDatiPrecedenti().contains("VALIDATA"));
            assertTrue(evento.getDatiSuccessivi().contains("DA_VERIFICARE"));
            verify(registrazioni).save(registrazione);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void rifiutaDocumentoSenzaRiepiloghiIva() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(42L);
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setDataDocumento(LocalDate.of(2026, 12, 10));
        documento.setDatiEstratti("""
            {"campiDocumento": {}, "riepiloghiIva": []}
            """);
        when(documenti.findById(42L)).thenReturn(Optional.of(documento));
        when(registrazioni.findByDocumentoId(42L)).thenReturn(Optional.empty());

        assertThrows(ResponseStatusException.class, () -> service.creaBozzaDaDocumento(42L));
        verify(registrazioni, never()).save(any());
    }

    @Test
    void nonDuplicaLaRegistrazioneGiaEsistente() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(43L);
        RegistrazioneIva esistente = new RegistrazioneIva();
        esistente.setId(9L);
        esistente.setDocumento(documento);
        esistente.setDataRegistrazione(LocalDate.of(2026, 12, 10));
        when(documenti.findById(43L)).thenReturn(Optional.of(documento));
        when(registrazioni.findByDocumentoId(43L)).thenReturn(Optional.of(esistente));

        var response = service.creaBozzaDaDocumento(43L);

        assertEquals(9L, response.id());
        verify(registrazioni, never()).save(any());
    }

    @Test
    void notaCreditoTd04ImportataNormalizzaSegnoSenzaAlterareRiepilogoXmlOriginale() throws Exception {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(9404L);
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setDataDocumento(LocalDate.of(2026, 12, 10));
        documento.setDatiEstratti("""
            {"campiDocumento":{"tipoDocumento":"TD04"},"direzioneConfermata":"ACQUISTO",
             "riepiloghiIva":[{"aliquotaIva":"22.00","imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}]}
            """);
        when(documenti.findById(9404L)).thenReturn(Optional.of(documento));
        when(registrazioni.findByDocumentoId(9404L)).thenReturn(Optional.empty());
        when(registrazioni.save(any(RegistrazioneIva.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.creaBozzaDaDocumento(9404L);

        assertEquals(new java.math.BigDecimal("-100.00"), response.righe().get(0).imponibile());
        assertEquals(new java.math.BigDecimal("-22.00"), response.righe().get(0).imposta());
        var original = new ObjectMapper().readTree(response.righe().get(0).datiOriginali());
        assertEquals("100.00", original.path("imponibile").asText());
        assertEquals("22.00", original.path("imposta").asText());
        assertEquals("TD04", response.tipoDocumentoXml());
    }

    @Test
    void notaCreditoTd08ImportataNormalizzaSegno() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(9408L);
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setDataDocumento(LocalDate.of(2026, 12, 10));
        documento.setDatiEstratti("""
            {"campiDocumento":{"tipoDocumento":"TD08"},"direzioneConfermata":"ACQUISTO",
             "riepiloghiIva":[{"aliquotaIva":"22.00","imponibile":"-100.00","imposta":"-22.00","esigibilitaIva":"I"}]}
            """);
        when(documenti.findById(9408L)).thenReturn(Optional.of(documento));
        when(registrazioni.findByDocumentoId(9408L)).thenReturn(Optional.empty());
        when(registrazioni.save(any(RegistrazioneIva.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.creaBozzaDaDocumento(9408L);

        assertEquals(new java.math.BigDecimal("-100.00"), response.righe().get(0).imponibile());
        assertEquals(new java.math.BigDecimal("-22.00"), response.righe().get(0).imposta());
    }

    @Test
    void notaDebitoTd05ImportataNormalizzaSegnoPositivo() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(9405L);
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setDataDocumento(LocalDate.of(2026, 12, 10));
        documento.setDatiEstratti("""
            {"campiDocumento":{"tipoDocumento":"TD05"},"direzioneConfermata":"ACQUISTO",
             "riepiloghiIva":[{"aliquotaIva":"22.00","imponibile":"-100.00","imposta":"-22.00","esigibilitaIva":"I"}]}
            """);
        when(documenti.findById(9405L)).thenReturn(Optional.of(documento));
        when(registrazioni.findByDocumentoId(9405L)).thenReturn(Optional.empty());
        when(registrazioni.save(any(RegistrazioneIva.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.creaBozzaDaDocumento(9405L);

        assertEquals(new java.math.BigDecimal("100.00"), response.righe().get(0).imponibile());
        assertEquals(new java.math.BigDecimal("22.00"), response.righe().get(0).imposta());
        assertEquals("TD05", response.tipoDocumentoXml());
    }

    @Test
    void notaDebitoTd09ImportataNormalizzaSegnoPositivo() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(9409L);
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setDataDocumento(LocalDate.of(2026, 12, 10));
        documento.setDatiEstratti("""
            {"campiDocumento":{"tipoDocumento":"TD09"},"direzioneConfermata":"ACQUISTO",
             "riepiloghiIva":[{"aliquotaIva":"22.00","imponibile":"100.00","imposta":"22.00","esigibilitaIva":"I"}]}
            """);
        when(documenti.findById(9409L)).thenReturn(Optional.of(documento));
        when(registrazioni.findByDocumentoId(9409L)).thenReturn(Optional.empty());
        when(registrazioni.save(any(RegistrazioneIva.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.creaBozzaDaDocumento(9409L);

        assertEquals(new java.math.BigDecimal("100.00"), response.righe().get(0).imponibile());
        assertEquals(new java.math.BigDecimal("22.00"), response.righe().get(0).imposta());
    }

}
