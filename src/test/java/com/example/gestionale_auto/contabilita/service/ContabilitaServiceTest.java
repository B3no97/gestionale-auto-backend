package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.repository.AnagraficaAmministrativaRepository;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.dto.*;
import com.example.gestionale_auto.contabilita.model.*;
import com.example.gestionale_auto.contabilita.repository.ContoContabileRepository;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.contabilita.repository.PeriodoContabileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ContabilitaServiceTest {
    private ContoContabileRepository conti;
    private PrimaNotaRepository primaNota;
    private DocumentoAmministrativoRepository documenti;
    private AnagraficaAmministrativaRepository anagrafiche;
    private PeriodoContabileRepository periodi;
    private ContabilitaService service;

    @BeforeEach
    void setUp() {
        conti = mock(ContoContabileRepository.class);
        primaNota = mock(PrimaNotaRepository.class);
        documenti = mock(DocumentoAmministrativoRepository.class);
        anagrafiche = mock(AnagraficaAmministrativaRepository.class);
        periodi = mock(PeriodoContabileRepository.class);
        service = new ContabilitaService(conti, primaNota, documenti, anagrafiche, periodi);
    }

    @Test
    void collegaUnaRigaDiPrimaNotaAllAnagraficaIndicata() {
        ContoContabile crediti = conto(1L, "110", true);
        crediti.setTipoPartitario(TipoPartitarioConto.CLIENTE);
        ContoContabile ricavi = conto(2L, "400", true);
        AnagraficaAmministrativa cliente = new AnagraficaAmministrativa();
        cliente.setId(55L);
        cliente.setDenominazione("Cliente di prova");
        cliente.setRuolo(AnagraficaAmministrativa.Ruolo.CLIENTE);
        when(conti.findById(1L)).thenReturn(Optional.of(crediti));
        when(conti.findById(2L)).thenReturn(Optional.of(ricavi));
        when(anagrafiche.findById(55L)).thenReturn(Optional.of(cliente));
        when(primaNota.save(any(PrimaNota.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PrimaNotaRequest request = new PrimaNotaRequest(
            LocalDate.of(2026, 12, 1),
            "Fattura cliente",
            null,
            OriginePrimaNota.MANUALE,
            null,
            null,
            List.of(
                new RigaPrimaNotaRequest(1L, 1, "Credito verso cliente",
                    new BigDecimal("100.00"), null, 55L),
                new RigaPrimaNotaRequest(2L, 2, "Ricavo", null, new BigDecimal("100.00"))
            )
        );

        var response = service.creaBozza(request);

        assertEquals(55L, response.righe().get(0).anagraficaId());
        assertEquals("Cliente di prova", response.righe().get(0).anagraficaDenominazione());
        assertNull(response.righe().get(1).anagraficaId());
        verify(anagrafiche).findById(55L);
    }

    @Test
    void rifiutaCollegamentoAnagraficaSeIlContoNonEConfiguratoPerIlPartitario() {
        ContoContabile contoGenerico = conto(1L, "110", true);
        AnagraficaAmministrativa cliente = new AnagraficaAmministrativa();
        cliente.setId(55L);
        cliente.setDenominazione("Cliente di prova");
        cliente.setRuolo(AnagraficaAmministrativa.Ruolo.CLIENTE);
        when(conti.findById(1L)).thenReturn(Optional.of(contoGenerico));
        when(anagrafiche.findById(55L)).thenReturn(Optional.of(cliente));

        PrimaNotaRequest request = new PrimaNotaRequest(
            LocalDate.of(2026, 12, 1), "Scrittura non valida", null,
            OriginePrimaNota.MANUALE, null, null,
            List.of(new RigaPrimaNotaRequest(1L, 1, "Credito", new BigDecimal("100.00"), null, 55L),
                new RigaPrimaNotaRequest(1L, 2, "Contropartita", null, new BigDecimal("100.00")))
        );

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.creaBozza(request));

        assertEquals(422, exception.getStatusCode().value());
        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void rifiutaClienteSuContoConfiguratoComeFornitore() {
        ContoContabile debitiFornitori = conto(1L, "210", true);
        debitiFornitori.setTipoPartitario(TipoPartitarioConto.FORNITORE);
        AnagraficaAmministrativa cliente = new AnagraficaAmministrativa();
        cliente.setId(55L);
        cliente.setDenominazione("Cliente di prova");
        cliente.setRuolo(AnagraficaAmministrativa.Ruolo.CLIENTE);
        when(conti.findById(1L)).thenReturn(Optional.of(debitiFornitori));
        when(anagrafiche.findById(55L)).thenReturn(Optional.of(cliente));

        PrimaNotaRequest request = new PrimaNotaRequest(
            LocalDate.of(2026, 12, 1), "Controparte non coerente", null,
            OriginePrimaNota.MANUALE, null, null,
            List.of(new RigaPrimaNotaRequest(1L, 1, "Debito", new BigDecimal("100.00"), null, 55L),
                new RigaPrimaNotaRequest(1L, 2, "Contropartita", null, new BigDecimal("100.00")))
        );

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.creaBozza(request));

        assertEquals(422, exception.getStatusCode().value());
        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void bloccaLaModificaDelTipoPartitarioDiUnContoGiaUtilizzato() {
        ContoContabile conto = conto(1L, "110", true);
        conto.setTipoPartitario(TipoPartitarioConto.CLIENTE);
        when(conti.findById(1L)).thenReturn(Optional.of(conto));
        when(conti.findByCodiceIgnoreCase("110")).thenReturn(Optional.of(conto));
        when(primaNota.existsByRighe_Conto_Id(1L)).thenReturn(true);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class, () ->
            service.aggiornaConto(1L, new ContoContabileRequest(
                "110", "Conto 110", ClasseConto.ATTIVITA, null, true, true, TipoPartitarioConto.FORNITORE)));

        assertEquals(409, exception.getStatusCode().value());
        assertEquals(TipoPartitarioConto.CLIENTE, conto.getTipoPartitario());
        verify(conti, never()).save(any(ContoContabile.class));
    }

    @Test
    void nonConsenteDiConfigurareUnContoDiGruppoComeContoPartitario() {
        when(conti.findByCodiceIgnoreCase("100")).thenReturn(Optional.empty());
        ContoContabileRequest request = new ContoContabileRequest(
            "100", "Crediti verso clienti", ClasseConto.ATTIVITA, null,
            false, true, TipoPartitarioConto.CLIENTE);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.creaConto(request));

        assertEquals(422, exception.getStatusCode().value());
        verify(conti, never()).save(any(ContoContabile.class));
    }

    @Test
    void nonContabilizzaUnaScritturaNonQuadrata() {
        ContoContabile cassa = conto(1L, "100", true);
        ContoContabile ricavi = conto(2L, "400", true);
        PrimaNota entry = entry(cassa, ricavi, "100.00", "90.00");
        when(primaNota.findWithDetailsByIdForUpdate(10L)).thenReturn(Optional.of(entry));

        assertThrows(ResponseStatusException.class, () -> service.contabilizza(10L));
        assertEquals(StatoPrimaNota.BOZZA, entry.getStato());
        verify(primaNota, never()).save(any());
    }

    @Test
    void contabilizzaUnaScritturaQuadrataConAlmenoDueRighe() {
        ContoContabile cassa = conto(1L, "100", true);
        ContoContabile ricavi = conto(2L, "400", true);
        PrimaNota entry = entry(cassa, ricavi, "100.00", "100.00");
        when(primaNota.findWithDetailsByIdForUpdate(11L)).thenReturn(Optional.of(entry));
        PeriodoContabile periodo = new PeriodoContabile();
        periodo.setId(2026L);
        periodo.setAnno(2026);
        periodo.setDataInizio(LocalDate.of(2026, 1, 1));
        periodo.setDataFine(LocalDate.of(2026, 12, 31));
        periodo.setStato(StatoPeriodoContabile.APERTO);
        when(periodi.findFirstByDataInizioLessThanEqualAndDataFineGreaterThanEqual(
            entry.getDataRegistrazione(), entry.getDataRegistrazione())).thenReturn(Optional.of(periodo));
        when(primaNota.save(any(PrimaNota.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.contabilizza(11L);

        assertEquals(StatoPrimaNota.CONTABILIZZATA, response.stato());
        assertEquals(0, response.differenza().compareTo(BigDecimal.ZERO));
        assertNotNull(response.contabilizzataIl());
        assertNotNull(response.utenteContabilizzazione());
    }

    @Test
    void rifiutaRigheConDareEAvereEntrambiValorizzati() {
        ContoContabile conto = conto(1L, "100", true);
        when(conti.findById(1L)).thenReturn(Optional.of(conto));
        PrimaNotaRequest request = new PrimaNotaRequest(
            LocalDate.of(2026, 12, 1),
            "Registrazione di prova",
            null,
            OriginePrimaNota.MANUALE,
            null,
            null,
            List.of(
                new RigaPrimaNotaRequest(1L, 1, "Riga errata", new BigDecimal("10.00"), new BigDecimal("10.00")),
                new RigaPrimaNotaRequest(1L, 2, "Contropartita", null, new BigDecimal("10.00"))
            )
        );

        assertThrows(ResponseStatusException.class, () -> service.creaBozza(request));
        verify(primaNota, never()).save(any());
    }

    @Test
    void nonModificaIlCodiceDiUnContoGiaUtilizzato() {
        ContoContabile conto = conto(1L, "100", true);
        when(conti.findById(1L)).thenReturn(Optional.of(conto));
        when(conti.findByCodiceIgnoreCase("101")).thenReturn(Optional.empty());
        when(primaNota.existsByRighe_Conto_Id(1L)).thenReturn(true);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class, () ->
            service.aggiornaConto(1L, new ContoContabileRequest(
                "101", "Conto 100", ClasseConto.ATTIVITA, null, true, true)));

        assertEquals(409, exception.getStatusCode().value());
        assertEquals("100", conto.getCodice());
        verify(conti, never()).save(any(ContoContabile.class));
    }

    @Test
    void nonModificaGerarchiaOMovimentabilitaDiUnContoGiaUtilizzato() {
        ContoContabile conto = conto(1L, "100", true);
        ContoContabile padre = conto(5L, "10", true);
        padre.setMovimentabile(false);
        conto.setContoPadre(padre);
        when(conti.findById(1L)).thenReturn(Optional.of(conto));
        when(conti.findByCodiceIgnoreCase("100")).thenReturn(Optional.of(conto));
        when(primaNota.existsByRighe_Conto_Id(1L)).thenReturn(true);

        ResponseStatusException cambioPadre = assertThrows(ResponseStatusException.class, () ->
            service.aggiornaConto(1L, new ContoContabileRequest(
                "100", "Conto 100", ClasseConto.ATTIVITA, 6L, true, true)));
        assertEquals(409, cambioPadre.getStatusCode().value());

        ResponseStatusException cambioMovimentabilita = assertThrows(ResponseStatusException.class, () ->
            service.aggiornaConto(1L, new ContoContabileRequest(
                "100", "Conto 100", ClasseConto.ATTIVITA, 5L, false, true)));
        assertEquals(409, cambioMovimentabilita.getStatusCode().value());
        verify(conti, never()).save(any(ContoContabile.class));
    }

    @Test
    void consenteDiDisattivareUnContoUtilizzatoSenzaAlterarneIdentita() {
        ContoContabile conto = conto(1L, "100", true);
        when(conti.findById(1L)).thenReturn(Optional.of(conto));
        when(conti.findByCodiceIgnoreCase("100")).thenReturn(Optional.of(conto));
        when(primaNota.existsByRighe_Conto_Id(1L)).thenReturn(true);
        when(conti.save(any(ContoContabile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.aggiornaConto(1L, new ContoContabileRequest(
            "100", "Conto 100", ClasseConto.ATTIVITA, null, true, false));

        assertFalse(response.attivo());
        assertFalse(conto.isAttivo());
        verify(conti).save(conto);
    }

    @Test
    void annullaUnaBozzaConservandoMotivoUtenteEData() {
        ContoContabile banca = conto(1L, "100", true);
        ContoContabile debiti = conto(2L, "200", true);
        PrimaNota bozza = entry(banca, debiti, "100.00", "100.00");
        bozza.setStato(StatoPrimaNota.BOZZA);
        when(primaNota.findWithDetailsByIdForUpdate(10L)).thenReturn(Optional.of(bozza));
        when(primaNota.save(any(PrimaNota.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.annullaBozza(10L, "Documento importato per errore");

        assertEquals(StatoPrimaNota.ANNULLATA, response.stato());
        assertEquals("Documento importato per errore", response.motivoAnnullamento());
        assertEquals("utente-non-identificato", response.utenteAnnullamento());
        assertNotNull(response.annullataIl());
        verify(primaNota).save(bozza);
    }

    @Test
    void nonAnnullaUnaRegistrazioneGiaContabilizzata() {
        ContoContabile banca = conto(1L, "100", true);
        ContoContabile debiti = conto(2L, "200", true);
        PrimaNota contabilizzata = entry(banca, debiti, "100.00", "100.00");
        contabilizzata.setStato(StatoPrimaNota.CONTABILIZZATA);
        when(primaNota.findWithDetailsByIdForUpdate(10L)).thenReturn(Optional.of(contabilizzata));

        assertThrows(ResponseStatusException.class,
            () -> service.annullaBozza(10L, "Non deve essere possibile"));

        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void stornaUnaScritturaCreandoUnaContropartitaEsattamenteInversa() {
        ContoContabile banca = conto(1L, "100", true);
        ContoContabile debiti = conto(2L, "200", true);
        PrimaNota originale = entry(banca, debiti, "1250.00", "1250.00");
        originale.setStato(StatoPrimaNota.CONTABILIZZATA);
        when(primaNota.findWithDetailsByIdForUpdate(10L)).thenReturn(Optional.of(originale));

        PeriodoContabile periodo = new PeriodoContabile();
        periodo.setId(2026L);
        periodo.setAnno(2026);
        periodo.setDataInizio(LocalDate.of(2026, 1, 1));
        periodo.setDataFine(LocalDate.of(2026, 12, 31));
        periodo.setStato(StatoPeriodoContabile.APERTO);
        LocalDate dataStorno = LocalDate.of(2026, 12, 10);
        when(periodi.findFirstByDataInizioLessThanEqualAndDataFineGreaterThanEqual(dataStorno, dataStorno))
            .thenReturn(Optional.of(periodo));
        when(primaNota.save(any(PrimaNota.class))).thenAnswer(invocation -> {
            PrimaNota storno = invocation.getArgument(0);
            storno.setId(99L);
            return storno;
        });

        var response = service.storna(10L,
            new StornoPrimaNotaRequest(dataStorno, "Documento registrato due volte"));

        assertEquals(99L, response.id());
        assertEquals(10L, response.stornoDiId());
        assertNull(response.stornoId());
        assertEquals("Documento registrato due volte", response.motivoStorno());
        assertEquals(StatoPrimaNota.CONTABILIZZATA, response.stato());
        assertEquals(0, response.totaleDare().compareTo(new BigDecimal("1250.00")));
        assertEquals(0, response.totaleAvere().compareTo(new BigDecimal("1250.00")));
        assertEquals(0, response.differenza().compareTo(BigDecimal.ZERO));
        assertEquals(0, response.righe().get(0).dare().compareTo(BigDecimal.ZERO));
        assertEquals(0, response.righe().get(0).avere().compareTo(new BigDecimal("1250.00")));
        assertEquals(0, response.righe().get(1).dare().compareTo(new BigDecimal("1250.00")));
        assertEquals(0, response.righe().get(1).avere().compareTo(BigDecimal.ZERO));
        assertEquals(99L, originale.getStorno().getId());
        assertEquals(StatoPrimaNota.STORNATA, originale.getStato());
        verify(primaNota).save(any(PrimaNota.class));
    }

    @Test
    void nonGeneraUnSecondoStornoSeLaScritturaEgiaStataStornata() {
        ContoContabile banca = conto(1L, "100", true);
        ContoContabile debiti = conto(2L, "200", true);
        PrimaNota originale = entry(banca, debiti, "100.00", "100.00");
        originale.setStato(StatoPrimaNota.CONTABILIZZATA);

        PrimaNota stornoEsistente = new PrimaNota();
        stornoEsistente.setId(90L);
        stornoEsistente.setDataRegistrazione(LocalDate.of(2026, 12, 10));
        stornoEsistente.setDescrizione("Storno già presente");
        stornoEsistente.setOrigine(OriginePrimaNota.RETTIFICA);
        stornoEsistente.setStato(StatoPrimaNota.CONTABILIZZATA);
        stornoEsistente.setUtenteCreazione("test");
        stornoEsistente.setStornoDi(originale);
        originale.setStorno(stornoEsistente);
        originale.setStato(StatoPrimaNota.STORNATA);
        RigaPrimaNota rigaDare = new RigaPrimaNota();
        rigaDare.setNumeroRiga(1);
        rigaDare.setConto(banca);
        rigaDare.setContoCodiceSnapshot(banca.getCodice());
        rigaDare.setContoDescrizioneSnapshot(banca.getDescrizione());
        rigaDare.setDare(BigDecimal.ZERO);
        rigaDare.setAvere(new BigDecimal("100.00"));
        stornoEsistente.aggiungiRiga(rigaDare);
        RigaPrimaNota rigaAvere = new RigaPrimaNota();
        rigaAvere.setNumeroRiga(2);
        rigaAvere.setConto(debiti);
        rigaAvere.setContoCodiceSnapshot(debiti.getCodice());
        rigaAvere.setContoDescrizioneSnapshot(debiti.getDescrizione());
        rigaAvere.setDare(new BigDecimal("100.00"));
        rigaAvere.setAvere(BigDecimal.ZERO);
        stornoEsistente.aggiungiRiga(rigaAvere);

        when(primaNota.findWithDetailsByIdForUpdate(10L)).thenReturn(Optional.of(originale));

        var response = service.storna(10L,
            new StornoPrimaNotaRequest(LocalDate.of(2026, 12, 11), "Richiesta ripetuta"));

        assertEquals(90L, response.id());
        assertEquals(10L, response.stornoDiId());
        verify(primaNota, never()).save(any(PrimaNota.class));
        verifyNoInteractions(periodi);
    }

    @Test
    void nonStornaSeLaDataRicadeInUnPeriodoChiuso() {
        ContoContabile banca = conto(1L, "100", true);
        ContoContabile debiti = conto(2L, "200", true);
        PrimaNota originale = entry(banca, debiti, "100.00", "100.00");
        originale.setStato(StatoPrimaNota.CONTABILIZZATA);
        when(primaNota.findWithDetailsByIdForUpdate(10L)).thenReturn(Optional.of(originale));

        PeriodoContabile periodo = new PeriodoContabile();
        periodo.setId(2026L);
        periodo.setAnno(2026);
        periodo.setDataInizio(LocalDate.of(2026, 1, 1));
        periodo.setDataFine(LocalDate.of(2026, 12, 31));
        periodo.setStato(StatoPeriodoContabile.CHIUSO);
        LocalDate dataStorno = LocalDate.of(2026, 12, 10);
        when(periodi.findFirstByDataInizioLessThanEqualAndDataFineGreaterThanEqual(dataStorno, dataStorno))
            .thenReturn(Optional.of(periodo));

        assertThrows(ResponseStatusException.class, () -> service.storna(10L,
            new StornoPrimaNotaRequest(dataStorno, "Correzione")));

        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void rifiutaBozzeSenzaAnagraficaPerContiClienteEFornitore() {
        for (TipoPartitarioConto tipo : List.of(TipoPartitarioConto.CLIENTE, TipoPartitarioConto.FORNITORE)) {
            ContoContabile contoPartitario = conto(1L, "110", true);
            contoPartitario.setTipoPartitario(tipo);
            when(conti.findById(1L)).thenReturn(Optional.of(contoPartitario));
            when(conti.findById(2L)).thenReturn(Optional.of(conto(2L, "400", true)));
            PrimaNotaRequest request = new PrimaNotaRequest(
                LocalDate.of(2026, 12, 1), "Controparte mancante", null,
                OriginePrimaNota.MANUALE, null, null,
                List.of(
                    new RigaPrimaNotaRequest(1L, 1, "Partitario", new BigDecimal("100.00"), null, null),
                    new RigaPrimaNotaRequest(2L, 2, "Contropartita", null, new BigDecimal("100.00"))
                )
            );
            ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.creaBozza(request));
            assertEquals(422, exception.getStatusCode().value());
        }
        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void accettaAnagraficaConRuoloEntrambiSuContoCliente() {
        ContoContabile crediti = conto(1L, "110", true);
        crediti.setTipoPartitario(TipoPartitarioConto.CLIENTE);
        AnagraficaAmministrativa mista = new AnagraficaAmministrativa();
        mista.setId(77L);
        mista.setDenominazione("Controparte mista");
        mista.setRuolo(AnagraficaAmministrativa.Ruolo.ENTRAMBI);
        when(conti.findById(1L)).thenReturn(Optional.of(crediti));
        when(conti.findById(2L)).thenReturn(Optional.of(conto(2L, "400", true)));
        when(anagrafiche.findById(77L)).thenReturn(Optional.of(mista));
        when(primaNota.save(any(PrimaNota.class))).thenAnswer(invocation -> invocation.getArgument(0));
        PrimaNotaRequest request = new PrimaNotaRequest(
            LocalDate.of(2026, 12, 1), "Controparte mista valida", null,
            OriginePrimaNota.MANUALE, null, null,
            List.of(
                new RigaPrimaNotaRequest(1L, 1, "Cliente", new BigDecimal("100.00"), null, 77L),
                new RigaPrimaNotaRequest(2L, 2, "Ricavo", null, new BigDecimal("100.00"))
            )
        );
        var response = service.creaBozza(request);
        assertEquals(77L, response.righe().get(0).anagraficaId());
    }

    @Test
    void ricontrollaAnagraficaMancanteSuBozzaPreesistentePrimaDiContabilizzare() {
        ContoContabile clienti = conto(1L, "110", true);
        clienti.setTipoPartitario(TipoPartitarioConto.CLIENTE);
        ContoContabile ricavi = conto(2L, "400", true);
        PrimaNota entry = entry(clienti, ricavi, "100.00", "100.00");
        when(primaNota.findWithDetailsByIdForUpdate(70L)).thenReturn(Optional.of(entry));
        when(periodi.findFirstByDataInizioLessThanEqualAndDataFineGreaterThanEqual(
            entry.getDataRegistrazione(), entry.getDataRegistrazione())).thenReturn(Optional.of(periodoAperto()));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.contabilizza(70L));
        assertEquals(422, exception.getStatusCode().value());
        assertEquals(StatoPrimaNota.BOZZA, entry.getStato());
        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void ricontrollaRuoloIncompatibileSuBozzaPreesistentePrimaDiContabilizzare() {
        ContoContabile clienti = conto(1L, "110", true);
        clienti.setTipoPartitario(TipoPartitarioConto.CLIENTE);
        ContoContabile ricavi = conto(2L, "400", true);
        AnagraficaAmministrativa fornitore = new AnagraficaAmministrativa();
        fornitore.setId(88L);
        fornitore.setDenominazione("Fornitore");
        fornitore.setRuolo(AnagraficaAmministrativa.Ruolo.FORNITORE);
        PrimaNota entry = entry(clienti, ricavi, "100.00", "100.00");
        entry.getRighe().get(0).setAnagrafica(fornitore);
        when(primaNota.findWithDetailsByIdForUpdate(71L)).thenReturn(Optional.of(entry));
        when(periodi.findFirstByDataInizioLessThanEqualAndDataFineGreaterThanEqual(
            entry.getDataRegistrazione(), entry.getDataRegistrazione())).thenReturn(Optional.of(periodoAperto()));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.contabilizza(71L));
        assertEquals(422, exception.getStatusCode().value());
        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void contabilizzaBozzaConControparteMistaValida() {
        ContoContabile clienti = conto(1L, "110", true);
        clienti.setTipoPartitario(TipoPartitarioConto.CLIENTE);
        ContoContabile ricavi = conto(2L, "400", true);
        AnagraficaAmministrativa mista = new AnagraficaAmministrativa();
        mista.setId(89L);
        mista.setDenominazione("Cliente e fornitore");
        mista.setRuolo(AnagraficaAmministrativa.Ruolo.ENTRAMBI);
        PrimaNota entry = entry(clienti, ricavi, "100.00", "100.00");
        entry.getRighe().get(0).setAnagrafica(mista);
        when(primaNota.findWithDetailsByIdForUpdate(72L)).thenReturn(Optional.of(entry));
        when(periodi.findFirstByDataInizioLessThanEqualAndDataFineGreaterThanEqual(
            entry.getDataRegistrazione(), entry.getDataRegistrazione())).thenReturn(Optional.of(periodoAperto()));
        when(primaNota.save(any(PrimaNota.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.contabilizza(72L);
        assertEquals(StatoPrimaNota.CONTABILIZZATA, response.stato());
        assertEquals(89L, response.righe().get(0).anagraficaId());
    }

    private PeriodoContabile periodoAperto() {
        PeriodoContabile periodo = new PeriodoContabile();
        periodo.setId(2026L);
        periodo.setAnno(2026);
        periodo.setDataInizio(LocalDate.of(2026, 1, 1));
        periodo.setDataFine(LocalDate.of(2026, 12, 31));
        periodo.setStato(StatoPeriodoContabile.APERTO);
        return periodo;
    }

    private ContoContabile conto(Long id, String codice, boolean attivo) {
        ContoContabile conto = new ContoContabile();
        conto.setId(id);
        conto.setCodice(codice);
        conto.setDescrizione("Conto " + codice);
        conto.setClasse(ClasseConto.ATTIVITA);
        conto.setAttivo(attivo);
        conto.setMovimentabile(true);
        return conto;
    }

    private PrimaNota entry(ContoContabile dare, ContoContabile avere, String importoDare, String importoAvere) {
        PrimaNota entry = new PrimaNota();
        entry.setId(10L);
        entry.setDataRegistrazione(LocalDate.of(2026, 12, 1));
        entry.setDescrizione("Registrazione di prova");
        entry.setStato(StatoPrimaNota.BOZZA);
        entry.setUtenteCreazione("test");
        RigaPrimaNota r1 = new RigaPrimaNota();
        r1.setNumeroRiga(1);
        r1.setConto(dare);
        r1.setContoCodiceSnapshot(dare.getCodice());
        r1.setContoDescrizioneSnapshot(dare.getDescrizione());
        r1.setDare(new BigDecimal(importoDare));
        r1.setAvere(BigDecimal.ZERO);
        entry.aggiungiRiga(r1);
        RigaPrimaNota r2 = new RigaPrimaNota();
        r2.setNumeroRiga(2);
        r2.setConto(avere);
        r2.setContoCodiceSnapshot(avere.getCodice());
        r2.setContoDescrizioneSnapshot(avere.getDescrizione());
        r2.setDare(BigDecimal.ZERO);
        r2.setAvere(new BigDecimal(importoAvere));
        entry.aggiungiRiga(r2);
        return entry;
    }
}
