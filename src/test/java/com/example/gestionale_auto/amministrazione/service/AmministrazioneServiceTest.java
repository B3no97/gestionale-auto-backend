package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.DocumentoRequest;
import com.example.gestionale_auto.amministrazione.model.AllegatoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.AllegatoAmministrativoRepository;
import com.example.gestionale_auto.amministrazione.repository.AnagraficaAmministrativaRepository;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AmministrazioneServiceTest {
    private AnagraficaAmministrativaRepository anagrafiche;
    private DocumentoAmministrativoRepository documenti;
    private AllegatoAmministrativoRepository allegati;
    private StorageDocumentiService storage;
    private RiconoscimentoAnagraficaService riconoscimento;
    private AmministrazioneService service;

    @BeforeEach
    void setUp() {
        anagrafiche = mock(AnagraficaAmministrativaRepository.class);
        documenti = mock(DocumentoAmministrativoRepository.class);
        allegati = mock(AllegatoAmministrativoRepository.class);
        storage = mock(StorageDocumentiService.class);
        riconoscimento = mock(RiconoscimentoAnagraficaService.class);
        service = new AmministrazioneService(anagrafiche, documenti, allegati, storage, riconoscimento);
        when(documenti.save(any(DocumentoAmministrativo.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void associaLaControparteRiconosciutaEConservaIlRisultatoNelloSnapshot() {
        AnagraficaAmministrativa fornitore = new AnagraficaAmministrativa();
        fornitore.setId(88L);
        fornitore.setDenominazione("Fornitore automatico");
        fornitore.setRuolo(AnagraficaAmministrativa.Ruolo.FORNITORE);
        var esito = new RiconoscimentoAnagraficaService.EsitoRiconoscimento(
            fornitore, "CREATA_AUTOMATICAMENTE", "Identificativo fiscale esatto.");
        when(riconoscimento.riconosci(any(DocumentoRequest.class), any()))
            .thenReturn(esito);
        when(riconoscimento.aggiungiEsitoAlSnapshot("{}", esito)).thenReturn(
            "{\"riconoscimentoAnagrafica\":{\"stato\":\"CREATA_AUTOMATICAMENTE\"}}");

        DocumentoRequest request = new DocumentoRequest(
            DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
            DocumentoAmministrativo.Stato.BOZZA,
            "FT-15",
            LocalDate.of(2026, 12, 24),
            null,
            null,
            null,
            null,
            null,
            "EUR",
            "Documento di acquisto"
        );

        DocumentoAmministrativo risultato = service.creaDocumentoImportato(request, "{}");

        assertSame(fornitore, risultato.getAnagrafica());
        assertTrue(risultato.getDatiEstratti().contains("CREATA_AUTOMATICAMENTE"));
        verify(riconoscimento).riconosci(request, "{}");
        verify(documenti, times(2)).save(any(DocumentoAmministrativo.class));
    }

    @Test
    void nonSostituisceUnaControparteSceltaManualmente() {
        AnagraficaAmministrativa scelta = new AnagraficaAmministrativa();
        scelta.setId(90L);
        scelta.setDenominazione("Controparte scelta");
        scelta.setRuolo(AnagraficaAmministrativa.Ruolo.FORNITORE);
        when(anagrafiche.findById(90L)).thenReturn(java.util.Optional.of(scelta));
        when(riconoscimento.riconosci(any(DocumentoRequest.class), any()))
            .thenReturn(new RiconoscimentoAnagraficaService.EsitoRiconoscimento(
                scelta, "SELEZIONATA_MANUALMENTE", "Scelta operatore."));
        when(riconoscimento.aggiungiEsitoAlSnapshot("{}", new RiconoscimentoAnagraficaService.EsitoRiconoscimento(
            scelta, "SELEZIONATA_MANUALMENTE", "Scelta operatore.")))
            .thenReturn("{\"riconoscimentoAnagrafica\":{\"stato\":\"SELEZIONATA_MANUALMENTE\"}}");

        DocumentoRequest request = new DocumentoRequest(
            DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
            DocumentoAmministrativo.Stato.BOZZA,
            "FT-16",
            LocalDate.of(2026, 12, 24),
            null,
            90L,
            null,
            null,
            null,
            "EUR",
            null
        );

        DocumentoAmministrativo risultato = service.creaDocumentoImportato(request, "{}");

        assertSame(scelta, risultato.getAnagrafica());
        verify(anagrafiche).findById(90L);
    }
}
