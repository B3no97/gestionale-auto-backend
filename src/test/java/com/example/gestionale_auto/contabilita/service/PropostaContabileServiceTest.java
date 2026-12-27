package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.dto.PrimaNotaResponse;
import com.example.gestionale_auto.contabilita.model.*;
import com.example.gestionale_auto.contabilita.repository.CausaleContabileRepository;
import com.example.gestionale_auto.contabilita.repository.PeriodoContabileRepository;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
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

class PropostaContabileServiceTest {
    private DocumentoAmministrativoRepository documenti;
    private CausaleContabileRepository causali;
    private PrimaNotaRepository primaNota;
    private PeriodoContabileRepository periodi;
    private ContabilitaService contabilita;
    private PropostaContabileService service;
    private DocumentoAmministrativo documento;
    private CausaleContabile causale;

    @BeforeEach
    void setUp() {
        documenti = mock(DocumentoAmministrativoRepository.class);
        causali = mock(CausaleContabileRepository.class);
        primaNota = mock(PrimaNotaRepository.class);
        periodi = mock(PeriodoContabileRepository.class);
        contabilita = mock(ContabilitaService.class);
        service = new PropostaContabileService(
            documenti, causali, primaNota, periodi, new ObjectMapper(), contabilita);

        documento = new DocumentoAmministrativo();
        documento.setId(10L);
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setNumeroDocumento("FT-2026-10");
        documento.setDataDocumento(LocalDate.of(2026, 6, 10));
        documento.setTotale(new BigDecimal("122.00"));
        documento.setImponibile(new BigDecimal("100.00"));
        documento.setImposta(new BigDecimal("22.00"));
        documento.setDatiEstratti("{}");

        causale = new CausaleContabile();
        causale.setId(20L);
        causale.setCodice("ACQ-GEN");
        causale.setDescrizione("Acquisto generico");
        causale.setTipoDocumento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        causale.setAttiva(true);
        causale.setVersione(1);
        causale.setRighe(List.of(
            rigaCausale(1, conto(1L, "300", ClasseConto.COSTO, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, false),
            rigaCausale(2, conto(2L, "210", ClasseConto.PASSIVITA, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.AVERE, false)
        ));

        when(documenti.findByIdForUpdate(10L)).thenReturn(Optional.of(documento));
        when(documenti.findById(10L)).thenReturn(Optional.of(documento));
        when(causali.findById(20L)).thenReturn(Optional.of(causale));
        when(primaNota.findByChiaveIdempotenza(anyString())).thenReturn(Optional.empty());
        when(primaNota.findFirstByDocumentoIdAndStornoDiIsNullOrderByIdDesc(10L)).thenReturn(Optional.empty());
        when(periodi.findFirstByDataInizioLessThanEqualAndDataFineGreaterThanEqual(
            documento.getDataDocumento(), documento.getDataDocumento())).thenReturn(Optional.of(periodoAperto()));
    }



    @Test
    void simulaLaBozzaEVerificaLaQuadraturaSenzaSalvare() {
        var esito = service.simulaBozza(10L, 20L);

        assertTrue(esito.quadrata());
        assertEquals(2, esito.righe());
        assertEquals(0, esito.dare().compareTo(new BigDecimal("122.00")));
        assertEquals(0, esito.avere().compareTo(new BigDecimal("122.00")));
        verify(primaNota, never()).save(any(PrimaNota.class));
        verify(documenti, never()).save(any(DocumentoAmministrativo.class));
    }

    @Test
    void simulaEBloccaLaBozzaQuandoDareEAvereNonQuadranoSenzaSalvare() {
        causale.setRighe(List.of(
            rigaCausale(1, conto(1L, "300", ClasseConto.COSTO, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, false),
            rigaCausale(2, conto(2L, "210", ClasseConto.PASSIVITA, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.IMPONIBILE_DOCUMENTO, VersoContabile.AVERE, false)
        ));

        var esito = service.simulaBozza(10L, 20L);

        assertFalse(esito.quadrata());
        assertTrue(esito.blocchi().stream().anyMatch(v -> v.contains("Quadratura non rispettata")));
        verify(primaNota, never()).save(any(PrimaNota.class));
        verify(documenti, never()).save(any(DocumentoAmministrativo.class));
    }

    @Test
    void bloccaProposteManualiEAutomaticheSuDocumentoArchiviato() {
        documento.setStato(DocumentoAmministrativo.Stato.ARCHIVIATO);
        when(documenti.findByIdForUpdate(10L)).thenReturn(Optional.of(documento));
        assertThrows(ResponseStatusException.class, () -> service.generaBozza(10L, 20L));
        assertThrows(ResponseStatusException.class, () -> service.generaBozzaAutomatica(10L));
        verify(primaNota, never()).save(any());
    }

    @Test
    void generaUnaBozzaInPartitaDoppiaSenzaContabilizzarla() {
        PrimaNotaResponse response = mock(PrimaNotaResponse.class);
        when(contabilita.dettaglioPrimaNota(50L)).thenReturn(response);
        when(primaNota.save(any(PrimaNota.class))).thenAnswer(invocation -> {
            PrimaNota nota = invocation.getArgument(0);
            nota.setId(50L);
            return nota;
        });

        PrimaNotaResponse risultato = service.generaBozza(10L, 20L);

        assertSame(response, risultato);
        var captor = org.mockito.ArgumentCaptor.forClass(PrimaNota.class);
        verify(primaNota).save(captor.capture());
        PrimaNota proposta = captor.getValue();
        assertEquals(StatoPrimaNota.BOZZA, proposta.getStato());
        assertEquals(OriginePrimaNota.DOCUMENTO, proposta.getOrigine());
        assertEquals(documento, proposta.getDocumento());
        assertEquals("DOCUMENTO:10:CAUSALE:20", proposta.getChiaveIdempotenza());
        assertEquals(2, proposta.getRighe().size());
        assertEquals(0, totale(proposta, true).compareTo(new BigDecimal("122.00")));
        assertEquals(0, totale(proposta, false).compareTo(new BigDecimal("122.00")));
        assertEquals(0, proposta.getRighe().get(0).getDare().compareTo(new BigDecimal("122.00")));
        assertEquals(0, proposta.getRighe().get(1).getAvere().compareTo(new BigDecimal("122.00")));
        verify(contabilita).dettaglioPrimaNota(50L);
    }

    @Test
    void nonSalvaUnaPropostaCheNonQuadra() {
        causale.setRighe(List.of(
            rigaCausale(1, conto(1L, "300", ClasseConto.COSTO, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, false),
            rigaCausale(2, conto(2L, "210", ClasseConto.PASSIVITA, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.IMPONIBILE_DOCUMENTO, VersoContabile.AVERE, false)
        ));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.generaBozza(10L, 20L));

        assertEquals(422, exception.getStatusCode().value());
        assertTrue(exception.getReason().contains("non è quadrata"));
        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void espandeIriepiloghiIvaInRigheDistinteSulloStessoConto() {
        documento.setTotale(new BigDecimal("300.00"));
        documento.setDatiEstratti("""
            {"riepiloghiIva":[
              {"aliquotaIva":"22.00","imponibile":"100.00","imposta":"22.00"},
              {"aliquotaIva":"10.00","imponibile":"200.00","imposta":"20.00"}
            ]}
            """);
        causale.setRighe(List.of(
            rigaCausale(1, conto(1L, "300", ClasseConto.COSTO, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.RIEPILOGO_IVA_IMPONIBILE, VersoContabile.DARE, false),
            rigaCausale(2, conto(2L, "210", ClasseConto.PASSIVITA, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.AVERE, false)
        ));
        when(primaNota.save(any(PrimaNota.class))).thenAnswer(invocation -> {
            PrimaNota nota = invocation.getArgument(0);
            nota.setId(51L);
            return nota;
        });
        when(contabilita.dettaglioPrimaNota(51L)).thenReturn(mock(PrimaNotaResponse.class));

        service.generaBozza(10L, 20L);

        var captor = org.mockito.ArgumentCaptor.forClass(PrimaNota.class);
        verify(primaNota).save(captor.capture());
        PrimaNota proposta = captor.getValue();
        assertEquals(3, proposta.getRighe().size());
        assertEquals(0, proposta.getRighe().get(0).getDare().compareTo(new BigDecimal("100.00")));
        assertEquals(0, proposta.getRighe().get(1).getDare().compareTo(new BigDecimal("200.00")));
        assertTrue(proposta.getRighe().get(0).getDescrizione().contains("22.00"));
        assertTrue(proposta.getRighe().get(1).getDescrizione().contains("10.00"));
        assertEquals(0, totale(proposta, true).compareTo(totale(proposta, false)));
    }

    @Test
    void gestisceLaRitenutaSeparandoDebitoVersoFornitoreEDErario() {
        documento.setDatiEstratti("""
            {"campiDocumento":{"ritenute":"10.00"}}
            """);
        causale.setRighe(List.of(
            rigaCausale(1, conto(1L, "300", ClasseConto.COSTO, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, false),
            rigaCausale(2, conto(2L, "210", ClasseConto.PASSIVITA, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.TOTALE_DOCUMENTO_MENO_RITENUTE, VersoContabile.AVERE, false),
            rigaCausale(3, conto(3L, "220", ClasseConto.PASSIVITA, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.RITENUTA_DOCUMENTO, VersoContabile.AVERE, false)
        ));
        when(primaNota.save(any(PrimaNota.class))).thenAnswer(invocation -> {
            PrimaNota nota = invocation.getArgument(0);
            nota.setId(52L);
            return nota;
        });
        when(contabilita.dettaglioPrimaNota(52L)).thenReturn(mock(PrimaNotaResponse.class));

        service.generaBozza(10L, 20L);

        var captor = org.mockito.ArgumentCaptor.forClass(PrimaNota.class);
        verify(primaNota).save(captor.capture());
        PrimaNota proposta = captor.getValue();
        assertEquals(3, proposta.getRighe().size());
        assertEquals(0, proposta.getRighe().get(0).getDare().compareTo(new BigDecimal("122.00")));
        assertEquals(0, proposta.getRighe().get(1).getAvere().compareTo(new BigDecimal("112.00")));
        assertEquals(0, proposta.getRighe().get(2).getAvere().compareTo(new BigDecimal("10.00")));
        assertEquals(0, totale(proposta, true).compareTo(new BigDecimal("122.00")));
        assertEquals(0, totale(proposta, false).compareTo(new BigDecimal("122.00")));
    }

    @Test
    void bloccaIlNettoRitenuteQuandoLaRitenutaEIndicataMaNonEstratta() {
        documento.setDatiEstratti("""
            {"campiDocumento":{"ritenutePresenti":"true"}}
            """);
        causale.setRighe(List.of(
            rigaCausale(1, conto(1L, "300", ClasseConto.COSTO, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, false),
            rigaCausale(2, conto(2L, "210", ClasseConto.PASSIVITA, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.TOTALE_DOCUMENTO_MENO_RITENUTE, VersoContabile.AVERE, false),
            rigaCausale(3, conto(3L, "220", ClasseConto.PASSIVITA, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.RITENUTA_DOCUMENTO, VersoContabile.AVERE, false)
        ));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.generaBozza(10L, 20L));

        assertEquals(422, exception.getStatusCode().value());
        assertTrue(exception.getReason().contains("ritenuta ma il relativo importo manca"));
        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void richiedeLaControparteQuandoLaCausaleUsaUnContoDiPartitario() {
        causale.setRighe(List.of(
            rigaCausale(1, conto(1L, "110", ClasseConto.ATTIVITA, TipoPartitarioConto.CLIENTE),
                FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, true),
            rigaCausale(2, conto(2L, "400", ClasseConto.RICAVO, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.AVERE, false)
        ));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.generaBozza(10L, 20L));

        assertEquals(422, exception.getStatusCode().value());
        assertTrue(exception.getReason().contains("non è collegato a un'anagrafica"));
        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void restituisceLaBozzaGiaGenerataSenzaDuplicarla() {
        PrimaNota esistente = new PrimaNota();
        esistente.setId(77L);
        esistente.setStato(StatoPrimaNota.BOZZA);
        when(primaNota.findByChiaveIdempotenza("DOCUMENTO:10:CAUSALE:20"))
            .thenReturn(Optional.of(esistente));
        PrimaNotaResponse response = mock(PrimaNotaResponse.class);
        when(contabilita.dettaglioPrimaNota(77L)).thenReturn(response);

        assertSame(response, service.generaBozza(10L, 20L));

        verify(primaNota, never()).save(any(PrimaNota.class));
        verify(periodi, never()).findFirstByDataInizioLessThanEqualAndDataFineGreaterThanEqual(any(), any());
    }

    @Test
    void bloccaLaPropostaAutomaticaQuandoLaDirezioneNonEConfermata() {
        documento.setDatiEstratti("""
            {"formato":"XML_FATTURAPA","direzioneSuggerita":"DA_VERIFICARE"}
            """);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.generaBozzaAutomatica(10L));

        assertEquals(422, exception.getStatusCode().value());
        assertTrue(exception.getReason().contains("Direzione del documento non confermata"));
        verify(causali, never()).findAllByTipoDocumentoAndAttivaTrueOrderByIdAsc(any());
        verify(primaNota, never()).save(any(PrimaNota.class));
        verify(contabilita, never()).contabilizza(any());
    }

    @Test
    void bloccaLaPropostaQuandoLaDirezioneConfermataRestaAnomala() {
        documento.setDatiEstratti("""
            {"formato":"XML_FATTURAPA","direzioneSuggerita":"ANOMALIA","direzioneConfermata":"ANOMALIA"}
            """);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.generaBozzaAutomatica(10L));

        assertEquals(422, exception.getStatusCode().value());
        assertTrue(exception.getReason().contains("Direzione del documento non confermata"));
        verify(causali, never()).findAllByTipoDocumentoAndAttivaTrueOrderByIdAsc(any());
        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void accettaLaDirezioneConfermataDallOperatoreAncheSeIlSuggerimentoEraDaVerificare() {
        documento.setDatiEstratti("""
            {"formato":"XML_FATTURAPA","direzioneSuggerita":"DA_VERIFICARE","direzioneConfermata":"ACQUISTO"}
            """);
        when(causali.findAllByTipoDocumentoAndAttivaTrueOrderByIdAsc(documento.getTipo()))
            .thenReturn(List.of(causale));
        when(primaNota.save(any(PrimaNota.class))).thenAnswer(invocation -> {
            PrimaNota nota = invocation.getArgument(0);
            nota.setId(62L);
            return nota;
        });
        PrimaNotaResponse response = mock(PrimaNotaResponse.class);
        when(contabilita.dettaglioPrimaNota(62L)).thenReturn(response);

        var risultato = service.generaBozzaAutomatica(10L);

        assertEquals(20L, risultato.causaleId());
        assertSame(response, risultato.proposta());
        verify(primaNota).save(any(PrimaNota.class));
    }

    @Test
    void bloccaAncheLaGenerazioneManualeSeLaDirezioneImportataNonEConfermata() {
        documento.setDatiEstratti("""
            {"formato":"XML_FATTURAPA","direzioneSuggerita":"DA_VERIFICARE"}
            """);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.generaBozza(10L, 20L));

        assertEquals(422, exception.getStatusCode().value());
        assertTrue(exception.getReason().contains("Direzione del documento non confermata"));
        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void bloccaLaPropostaSeIlTotaleEstrattoManca() {
        documento.setTotale(null);
        documento.setDatiEstratti("""
            {"formato":"XML_FATTURAPA","direzioneConfermata":"ACQUISTO","campiDocumento":{}}
            """);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.generaBozza(10L, 20L));

        assertEquals(422, exception.getStatusCode().value());
        assertTrue(exception.getReason().contains("totale documento"));
        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void bloccaLaPropostaSeIlTotaleEstrattoNonEUnNumero() {
        documento.setTotale(null);
        documento.setDatiEstratti("""
            {"formato":"XML_FATTURAPA","direzioneConfermata":"ACQUISTO",
             "campiDocumento":{"importoTotaleDocumento":"importo-errato"}}
            """);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.generaBozza(10L, 20L));

        assertEquals(422, exception.getStatusCode().value());
        assertTrue(exception.getReason().contains("importo non numerico"));
        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void bloccaLaPropostaQuandoUnRiepilogoIvaEIncompleto() {
        documento.setDatiEstratti("""
            {"formato":"XML_FATTURAPA","direzioneConfermata":"ACQUISTO",
             "riepiloghiIva":[{"aliquotaIva":"22.00","imponibile":"100.00"}]}
            """);
        causale.setRighe(List.of(
            rigaCausale(1, conto(1L, "300", ClasseConto.COSTO, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.RIEPILOGO_IVA_IMPONIBILE, VersoContabile.DARE, false),
            rigaCausale(2, conto(2L, "210", ClasseConto.PASSIVITA, TipoPartitarioConto.NESSUNO),
                FonteImportoContabile.RIEPILOGO_IVA_IMPOSTA, VersoContabile.AVERE, false)
        ));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.generaBozza(10L, 20L));

        assertEquals(422, exception.getStatusCode().value());
        assertTrue(exception.getReason().contains("non contiene il campo imposta"));
        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void selezionaLaCausaleGenericaQuandoEUnicaDisponibile() {
        when(causali.findAllByTipoDocumentoAndAttivaTrueOrderByIdAsc(documento.getTipo()))
            .thenReturn(List.of(causale));
        when(primaNota.save(any(PrimaNota.class))).thenAnswer(invocation -> {
            PrimaNota nota = invocation.getArgument(0);
            nota.setId(60L);
            return nota;
        });
        PrimaNotaResponse response = mock(PrimaNotaResponse.class);
        when(contabilita.dettaglioPrimaNota(60L)).thenReturn(response);

        var risultato = service.generaBozzaAutomatica(10L);

        assertEquals(20L, risultato.causaleId());
        assertEquals("ACQ-GEN", risultato.codiceCausale());
        assertEquals(1, risultato.versioneCausale());
        assertEquals(0, risultato.confidenzaAbbinamento().compareTo(new BigDecimal("85.00")));
        assertTrue(risultato.motivazioneAbbinamento().contains("generica"));
        assertSame(response, risultato.proposta());
    }

    @Test
    void preferisceLaCausaleSpecificadellaControparteAllaRegolaGenerica() {
        com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa fornitore =
            new com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa();
        fornitore.setId(75L);
        fornitore.setDenominazione("Fornitore ricorrente");
        fornitore.setRuolo(com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa.Ruolo.FORNITORE);
        documento.setAnagrafica(fornitore);

        CausaleContabile specifica = new CausaleContabile();
        specifica.setId(21L);
        specifica.setCodice("ACQ-FORN-75");
        specifica.setDescrizione("Acquisto fornitore ricorrente");
        specifica.setTipoDocumento(documento.getTipo());
        specifica.setAttiva(true);
        specifica.setVersione(2);
        specifica.setAnagrafica(fornitore);
        specifica.setRighe(causale.getRighe());

        when(causali.findAllByTipoDocumentoAndAttivaTrueOrderByIdAsc(documento.getTipo()))
            .thenReturn(List.of(causale, specifica));
        when(causali.findById(21L)).thenReturn(Optional.of(specifica));
        when(primaNota.findByChiaveIdempotenza("DOCUMENTO:10:CAUSALE:21")).thenReturn(Optional.empty());
        when(primaNota.save(any(PrimaNota.class))).thenAnswer(invocation -> {
            PrimaNota nota = invocation.getArgument(0);
            nota.setId(61L);
            return nota;
        });
        when(contabilita.dettaglioPrimaNota(61L)).thenReturn(mock(PrimaNotaResponse.class));

        var risultato = service.generaBozzaAutomatica(10L);

        assertEquals(21L, risultato.causaleId());
        assertEquals("ACQ-FORN-75", risultato.codiceCausale());
        assertEquals(0, risultato.confidenzaAbbinamento().compareTo(new BigDecimal("100.00")));
        assertTrue(risultato.motivazioneAbbinamento().contains("esatta"));
    }

    @Test
    void nonSceglieArbitrariamenteTraPiuCausaliGeneriche() {
        CausaleContabile altra = new CausaleContabile();
        altra.setId(22L);
        altra.setCodice("ACQ-GEN-2");
        altra.setDescrizione("Seconda causale generica");
        altra.setTipoDocumento(documento.getTipo());
        altra.setAttiva(true);
        altra.setVersione(1);

        when(causali.findAllByTipoDocumentoAndAttivaTrueOrderByIdAsc(documento.getTipo()))
            .thenReturn(List.of(causale, altra));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.generaBozzaAutomatica(10L));

        assertEquals(409, exception.getStatusCode().value());
        assertTrue(exception.getReason().contains("più causali generiche"));
        verify(primaNota, never()).save(any(PrimaNota.class));
        verify(contabilita, never()).dettaglioPrimaNota(any());
    }

    @Test
    void segnalaQuandoMancaUnaRegolaPerIlTipoDocumento() {
        when(causali.findAllByTipoDocumentoAndAttivaTrueOrderByIdAsc(documento.getTipo()))
            .thenReturn(List.of());

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.generaBozzaAutomatica(10L));

        assertEquals(422, exception.getStatusCode().value());
        assertTrue(exception.getReason().contains("Non esiste ancora una causale"));
        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    @Test
    void bloccaLaPropostaSeIlDocumentoEgiaCollegatoAdAltraScrittura() {
        PrimaNota collegata = new PrimaNota();
        collegata.setId(90L);
        collegata.setStato(StatoPrimaNota.CONTABILIZZATA);
        when(primaNota.findFirstByDocumentoIdAndStornoDiIsNullOrderByIdDesc(10L))
            .thenReturn(Optional.of(collegata));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.generaBozza(10L, 20L));

        assertEquals(409, exception.getStatusCode().value());
        verify(primaNota, never()).save(any(PrimaNota.class));
    }

    private RigaCausaleContabile rigaCausale(
            int numero, ContoContabile conto, FonteImportoContabile fonte,
            VersoContabile verso, boolean associaAnagrafica) {
        RigaCausaleContabile riga = new RigaCausaleContabile();
        riga.setNumeroRiga(numero);
        riga.setConto(conto);
        riga.setFonteImporto(fonte);
        riga.setVerso(verso);
        riga.setDescrizione("Riga di prova");
        riga.setAssociaAnagraficaDocumento(associaAnagrafica);
        return riga;
    }

    private ContoContabile conto(Long id, String codice, ClasseConto classe, TipoPartitarioConto tipo) {
        ContoContabile conto = new ContoContabile();
        conto.setId(id);
        conto.setCodice(codice);
        conto.setDescrizione("Conto " + codice);
        conto.setClasse(classe);
        conto.setTipoPartitario(tipo);
        conto.setMovimentabile(true);
        conto.setAttivo(true);
        return conto;
    }

    private PeriodoContabile periodoAperto() {
        PeriodoContabile periodo = new PeriodoContabile();
        periodo.setId(1L);
        periodo.setAnno(2026);
        periodo.setDataInizio(LocalDate.of(2026, 1, 1));
        periodo.setDataFine(LocalDate.of(2026, 12, 31));
        periodo.setStato(StatoPeriodoContabile.APERTO);
        return periodo;
    }

    private BigDecimal totale(PrimaNota nota, boolean dare) {
        return nota.getRighe().stream()
            .map(r -> dare ? r.getDare() : r.getAvere())
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
