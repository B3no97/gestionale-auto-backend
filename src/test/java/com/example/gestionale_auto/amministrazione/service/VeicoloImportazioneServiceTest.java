package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VeicoloImportazioneServiceTest {
    private AutoRepository autos;
    private ImportazioneDocumentaleRepository imports;
    private VeicoloImportazioneService service;

    @BeforeEach void setUp() {
        autos = mock(AutoRepository.class);
        imports = mock(ImportazioneDocumentaleRepository.class);
        service = new VeicoloImportazioneService(autos, imports, new ObjectMapper());
    }

    private Auto auto(long id, String plate, String vin) {
        Auto a = new Auto(); a.setId(id); a.setTarga(plate); a.setNumeroTelaio(vin);
        a.setMarca("Fiat"); a.setModello("Panda"); a.setStato(Auto.StatoAuto.Disponibile); return a;
    }
    private ImportazioneDocumentale item(String json) {
        ImportazioneDocumentale i = new ImportazioneDocumentale(); i.setId(7L); i.setAnteprimaJson(json); return i;
    }

    @Test void ricercaTargaNormalizzataTrovaVeicolo() {
        when(autos.findAll()).thenReturn(List.of(auto(12,"AB123CD","VIN123")));
        var found = service.cercaPerTarga(" ab 123-cd ");
        assertEquals(1, found.size()); assertEquals(12L, found.get(0).id());
    }

    @Test void ricercaTargaNonTrovataRitornaListaVuota() {
        when(autos.findAll()).thenReturn(List.of(auto(12,"AB123CD","VIN123")));
        assertEquals("TARGA_NON_TROVATA", service.cercaPerTarga("ZZ999ZZ", 4).get(0).codiceErrore());
        assertEquals(4, service.cercaPerTarga("ZZ999ZZ", 4).get(0).riga());
    }

    @Test void propostaUnivocaRichiedeComunqueSelezioneEsplicita() {
        when(imports.findById(7L)).thenReturn(Optional.of(item("{\"veicolo\":{\"targa\":\"ab123cd\",\"telaio\":\"VIN123\"}}")));
        when(autos.findAll()).thenReturn(List.of(auto(12,"AB123CD","VIN123")));
        var proposal = service.proposta(7L);
        assertEquals("PROPOSTO", proposal.stato());
        assertEquals("Disponibile", proposal.statoVeicolo()); assertEquals(12L, proposal.id());
        assertTrue(proposal.messaggio().contains("non seleziona"));
    }

    @Test void proposalWithoutMatchStaysToVerifyAndNeverCreatesVehicle() {
        when(imports.findById(7L)).thenReturn(Optional.of(item("{\"veicolo\":{\"targa\":\"ZZ999ZZ\"}}")));
        when(autos.findAll()).thenReturn(List.of(auto(12,"AB123CD","VIN123")));
        var proposal = service.proposta(7L);
        assertEquals("TARGA_NON_TROVATA", proposal.codiceErrore());
        verify(autos, never()).save(any());
    }

    @Test void conflictingPlateAndVinIsRejected() {
        when(imports.findById(7L)).thenReturn(Optional.of(item("{\"veicolo\":{\"targa\":\"AB123CD\",\"telaio\":\"VIN999\"}}")));
        when(autos.findAll()).thenReturn(List.of(auto(12,"AB123CD","VIN123"), auto(13,"ZZ999ZZ","VIN999")));
        assertEquals("VEICOLO_INCOERENTE", service.proposta(7L).codiceErrore());
    }

    @Test void explicitSelectionMustMatchDocumentIdentity() {
        when(imports.findById(7L)).thenReturn(Optional.of(item("{\"veicolo\":{\"targa\":\"AB123CD\"}}")));
        when(autos.findById(13L)).thenReturn(Optional.of(auto(13,"ZZ999ZZ","VIN999")));
        assertEquals("VEICOLO_INCOERENTE", service.validaSelezione(7L,13L,2).codiceErrore());
        assertEquals(2, service.validaSelezione(7L,13L,2).riga());
    }

    @Test void missingVehicleIsStructuredAndKeepsN5Unverified() {
        when(imports.findById(7L)).thenReturn(Optional.of(item("{\"veicolo\":{\"targa\":\"AB123CD\"}}")));
        var result = service.validaSelezione(7L,null,3);
        assertEquals("VEICOLO_MANCANTE", result.codiceErrore());
        assertEquals("DA_VERIFICARE", result.stato());
        assertEquals(3, result.riga());
    }
}
