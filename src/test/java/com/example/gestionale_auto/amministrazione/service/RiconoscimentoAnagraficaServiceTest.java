package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.DocumentoRequest;
import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.AnagraficaAmministrativaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RiconoscimentoAnagraficaServiceTest {
    private AnagraficaAmministrativaRepository anagrafiche;
    private RiconoscimentoAnagraficaService service;

    @BeforeEach
    void setUp() {
        anagrafiche = mock(AnagraficaAmministrativaRepository.class);
        service = new RiconoscimentoAnagraficaService(anagrafiche, new ObjectMapper());
        when(anagrafiche.findAllByOrderByDenominazioneAsc()).thenReturn(List.of());
        when(anagrafiche.save(any(AnagraficaAmministrativa.class)))
            .thenAnswer(invocation -> {
                AnagraficaAmministrativa anagrafica = invocation.getArgument(0);
                if (anagrafica.getId() == null) anagrafica.setId(100L);
                return anagrafica;
            });
    }

    @Test
    void creaAutomaticamenteIlFornitoreDallaPartitaIvaEstrattaDallaFattura() {
        DocumentoRequest documento = documento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO, null);
        String snapshot = """
            {
              "campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
              "cedentePrestatore":{
                "denominazione":"Fornitore S.r.l.",
                "idPaese":"IT",
                "partitaIva":"01234567890",
                "codiceFiscale":"01234567890",
                "indirizzo":"Via Roma 10",
                "cap":"38062",
                "comune":"Arco",
                "provincia":"TN"
              },
              "cessionarioCommittente":{"partitaIva":"02774460204"}
            }
            """;

        var esito = service.riconosci(documento, snapshot);

        assertEquals("CREATA_AUTOMATICAMENTE", esito.stato());
        assertNotNull(esito.anagrafica());
        assertEquals(100L, esito.anagrafica().getId());
        assertEquals("Fornitore S.r.l.", esito.anagrafica().getDenominazione());
        assertEquals(AnagraficaAmministrativa.Ruolo.FORNITORE, esito.anagrafica().getRuolo());
        assertEquals("01234567890", esito.anagrafica().getPartitaIva());
        assertEquals("Via Roma 10", esito.anagrafica().getIndirizzo());
        verify(anagrafiche).save(any(AnagraficaAmministrativa.class));
    }

    @Test
    void riutilizzaAnagraficaEsistenteEImpostaRuoloEntrambiQuandoLaControparteOperaInEntrambeLeDirezioni() {
        AnagraficaAmministrativa esistente = new AnagraficaAmministrativa();
        esistente.setId(7L);
        esistente.setDenominazione("Cliente già censito");
        esistente.setPartitaIva("01234567890");
        esistente.setRuolo(AnagraficaAmministrativa.Ruolo.CLIENTE);
        when(anagrafiche.findAllByOrderByDenominazioneAsc()).thenReturn(List.of(esistente));

        String snapshot = """
            {
              "campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
              "cedentePrestatore":{"denominazione":"Fornitore S.r.l.","partitaIva":"01234567890","idPaese":"IT"}
            }
            """;

        var esito = service.riconosci(documento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO, null), snapshot);

        assertEquals("ASSOCIATA_ESISTENTE", esito.stato());
        assertSame(esistente, esito.anagrafica());
        assertEquals(AnagraficaAmministrativa.Ruolo.ENTRAMBI, esistente.getRuolo());
        verify(anagrafiche).save(esistente);
    }

    @Test
    void nonAssociaAutomaticamenteIdentificativiChePuntanoADueAnagraficheDiverse() {
        AnagraficaAmministrativa partitaIvaOwner = anagrafica(1L, "Azienda A", "01234567890", null);
        AnagraficaAmministrativa codiceFiscaleOwner = anagrafica(2L, "Azienda B", null, "RSSMRA80A01H501U");
        when(anagrafiche.findAllByOrderByDenominazioneAsc())
            .thenReturn(List.of(partitaIvaOwner, codiceFiscaleOwner));

        String snapshot = """
            {
              "campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
              "cedentePrestatore":{
                "denominazione":"Fornitore in conflitto",
                "idPaese":"IT",
                "partitaIva":"01234567890",
                "codiceFiscale":"RSSMRA80A01H501U"
              }
            }
            """;

        var esito = service.riconosci(documento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO, null), snapshot);

        assertEquals("CONFLITTO", esito.stato());
        assertNull(esito.anagrafica());
        verify(anagrafiche, never()).save(any(AnagraficaAmministrativa.class));
    }

    @Test
    void nonCreaAnagraficheQuandoMancaUnIdentificativoFiscale() {
        String snapshot = """
            {
              "campiDocumento":{"direzioneSuggerita":"ACQUISTO"},
              "cedentePrestatore":{"denominazione":"Fornitore senza identificativo"}
            }
            """;

        var esito = service.riconosci(documento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO, null), snapshot);

        assertEquals("DA_VERIFICARE", esito.stato());
        assertNull(esito.anagrafica());
        verify(anagrafiche, never()).save(any(AnagraficaAmministrativa.class));
    }

    @Test
    void usaIlCodiceFiscaleDelVenditoreNellAttoPdfQuandoNonEpresenteNelBloccoSoggetto() {
        String snapshot = """
            {
              "formato":"PDF_ATTO_PRIVATO",
              "cedentePrestatore":{"denominazione":"Mario Rossi"},
              "veicolo":{"codiceFiscaleVenditore":"RSSMRA80A01H501U"}
            }
            """;

        var esito = service.riconosci(documento(DocumentoAmministrativo.Tipo.ATTO_ACQUISTO, null), snapshot);

        assertEquals("CREATA_AUTOMATICAMENTE", esito.stato());
        assertEquals("RSSMRA80A01H501U", esito.anagrafica().getCodiceFiscale());
        assertEquals(AnagraficaAmministrativa.Ruolo.FORNITORE, esito.anagrafica().getRuolo());
    }

    @Test
    void conservaLaControparteSeSelezionataEsplicitamente() {
        AnagraficaAmministrativa scelta = anagrafica(44L, "Controparte scelta", "01234567890", null);
        when(anagrafiche.findById(44L)).thenReturn(Optional.of(scelta));

        var esito = service.riconosci(documento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO, 44L), "{}");

        assertEquals("SELEZIONATA_MANUALMENTE", esito.stato());
        assertSame(scelta, esito.anagrafica());
        verify(anagrafiche, never()).findAllByOrderByDenominazioneAsc();
    }

    @Test
    void aggiungeAlSnapshotIlRisultatoDelRiconoscimentoSenzaEliminareIDatiOriginali() throws Exception {
        AnagraficaAmministrativa anagrafica = anagrafica(50L, "Fornitore", "01234567890", null);
        var esito = new RiconoscimentoAnagraficaService.EsitoRiconoscimento(
            anagrafica, "ASSOCIATA_ESISTENTE", "Identificativo fiscale esatto.");
        String aggiornato = service.aggiungiEsitoAlSnapshot("{\"campiDocumento\":{\"numero\":\"1\"}}", esito);

        var root = new ObjectMapper().readTree(aggiornato);
        assertEquals("1", root.path("campiDocumento").path("numero").asText());
        assertEquals("ASSOCIATA_ESISTENTE", root.path("riconoscimentoAnagrafica").path("stato").asText());
        assertEquals(50L, root.path("riconoscimentoAnagrafica").path("anagraficaId").asLong());
    }

    private DocumentoRequest documento(DocumentoAmministrativo.Tipo tipo, Long anagraficaId) {
        return new DocumentoRequest(tipo, DocumentoAmministrativo.Stato.BOZZA, "FT-1",
            LocalDate.of(2026, 12, 24), null, anagraficaId, null, null, null, "EUR", null);
    }

    private AnagraficaAmministrativa anagrafica(Long id, String denominazione,
            String partitaIva, String codiceFiscale) {
        AnagraficaAmministrativa entity = new AnagraficaAmministrativa();
        entity.setId(id);
        entity.setDenominazione(denominazione);
        entity.setPartitaIva(partitaIva);
        entity.setCodiceFiscale(codiceFiscale);
        entity.setRuolo(AnagraficaAmministrativa.Ruolo.ALTRO);
        return entity;
    }
}
