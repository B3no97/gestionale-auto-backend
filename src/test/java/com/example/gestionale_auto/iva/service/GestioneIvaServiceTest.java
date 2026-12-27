package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.dto.RegimeIvaVeicoloRequest;
import com.example.gestionale_auto.iva.dto.ConfigurazioneIvaRequest;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.ConfigurazioneIvaRepository;
import com.example.gestionale_auto.iva.repository.RegimeIvaVeicoloRepository;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GestioneIvaServiceTest {
    private ConfigurazioneIvaRepository configurazioni;
    private RegimeIvaVeicoloRepository regimiVeicoli;
    private AutoRepository autoRepository;
    private DocumentoAmministrativoRepository documenti;
    private GestioneIvaService service;

    @BeforeEach
    void setUp() {
        configurazioni = mock(ConfigurazioneIvaRepository.class);
        regimiVeicoli = mock(RegimeIvaVeicoloRepository.class);
        autoRepository = mock(AutoRepository.class);
        documenti = mock(DocumentoAmministrativoRepository.class);
        service = new GestioneIvaService(configurazioni, regimiVeicoli, autoRepository, documenti);
    }

    @Test
    void consenteMetodoMargineGlobaleConRegimeMistoConfermato() {
        when(configurazioni.findById(1L)).thenReturn(Optional.empty());
        when(configurazioni.save(any(ConfigurazioneIva.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.salvaConfigurazione(new ConfigurazioneIvaRequest(
            "02774460204",
            ConfigurazioneIva.RegimeFiscale.MISTO,
            MetodoMargine.GLOBALE,
            PeriodicitaIva.MENSILE,
            RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542,
            StatoConfigurazioneIva.CONFERMATA,
            java.time.LocalDate.of(2027, 1, 1),
            "Regime misto da applicare in base alla provenienza dei veicoli"
        ));

        assertEquals(ConfigurazioneIva.RegimeFiscale.MISTO, response.regimeFiscale());
        assertEquals(MetodoMargine.GLOBALE, response.metodoMargine());
        assertEquals(StatoConfigurazioneIva.CONFERMATA, response.stato());
    }

    @Test
    void mantieneNoteEsistentiEAccodaSoloIlNuovoTesto() {
        ConfigurazioneIva existing = new ConfigurazioneIva();
        existing.setNote("Decisione iniziale: regime globale trimestrale.");
        when(configurazioni.findById(1L)).thenReturn(Optional.of(existing));
        when(configurazioni.save(any(ConfigurazioneIva.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.salvaConfigurazione(new ConfigurazioneIvaRequest(
            "02774460204", ConfigurazioneIva.RegimeFiscale.MARGINE, MetodoMargine.GLOBALE,
            PeriodicitaIva.TRIMESTRALE, RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542, StatoConfigurazioneIva.CONFERMATA,
            java.time.LocalDate.of(2026, 1, 1),
            "Decisione iniziale: regime globale trimestrale.\n\nNuova decisione: decorrenza confermata."
        ));

        assertTrue(response.note().startsWith("Decisione iniziale: regime globale trimestrale."));
        assertTrue(response.note().contains("Nuova decisione: decorrenza confermata."));
        assertEquals(StatoConfigurazioneIva.CONFERMATA, response.stato());
        assertEquals(MetodoMargine.GLOBALE, response.metodoMargine());
        verify(configurazioni).save(existing);
    }

    @Test
    void nonDuplicaNoteSeIlClientRimandaIlTestoGiaSalvato() {
        ConfigurazioneIva existing = new ConfigurazioneIva();
        existing.setNote("Decisione iniziale già registrata.");
        when(configurazioni.findById(1L)).thenReturn(Optional.of(existing));
        when(configurazioni.save(any(ConfigurazioneIva.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.salvaConfigurazione(new ConfigurazioneIvaRequest(
            "02774460204", ConfigurazioneIva.RegimeFiscale.MARGINE, MetodoMargine.GLOBALE,
            PeriodicitaIva.TRIMESTRALE, RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542,
            StatoConfigurazioneIva.CONFERMATA,
            java.time.LocalDate.of(2026, 1, 1), "Decisione iniziale già registrata."
        ));

        assertTrue(response.note().startsWith("Decisione iniziale già registrata."));
        assertTrue(response.note().contains("periodicità IVA impostata a TRIMESTRALE"));
    }

    @Test
    void impostaOpzioneArt7ComeDefaultERegistraLaScelta() {
        when(configurazioni.findById(1L)).thenReturn(Optional.empty());
        when(configurazioni.save(any(ConfigurazioneIva.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.salvaConfigurazione(new ConfigurazioneIvaRequest(
            "02774460204", ConfigurazioneIva.RegimeFiscale.MARGINE, MetodoMargine.GLOBALE,
            PeriodicitaIva.TRIMESTRALE, RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542,
            StatoConfigurazioneIva.CONFERMATA, java.time.LocalDate.of(2026, 1, 1),
            "Conferma Simone: trimestrale per opzione."
        ));

        assertEquals(RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542, response.regimeVersamentoTrimestrale());
        assertTrue(response.note().contains("Conferma Simone: trimestrale per opzione."));
    }

    @Test
    void cambioRegimeVersamentoVieneAccodatoAlleNoteAudit() {
        ConfigurazioneIva existing = new ConfigurazioneIva();
        existing.setNote("Decisione iniziale: IVA a margine.");
        when(configurazioni.findById(1L)).thenReturn(Optional.of(existing));
        when(configurazioni.save(any(ConfigurazioneIva.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.salvaConfigurazione(new ConfigurazioneIvaRequest(
            "02774460204", ConfigurazioneIva.RegimeFiscale.MARGINE, MetodoMargine.GLOBALE,
            PeriodicitaIva.TRIMESTRALE, RegimeVersamentoTrimestrale.SPECIALE_ART74_COMMA4,
            StatoConfigurazioneIva.CONFERMATA, java.time.LocalDate.of(2026, 1, 1),
            "Decisione iniziale: IVA a margine."
        ));

        assertEquals(RegimeVersamentoTrimestrale.SPECIALE_ART74_COMMA4, response.regimeVersamentoTrimestrale());
        assertTrue(response.note().contains("Conferma operativa Simone"));
        assertTrue(response.note().contains("SPECIALE_ART74_COMMA4"));
        assertTrue(response.note().contains("periodicità IVA impostata a TRIMESTRALE"));
    }

    @Test
    void nonConsenteDiValidareUnVeicoloConMetodoMargineDaVerificare() {
        Auto auto = new Auto();
        auto.setId(12L);
        when(autoRepository.findById(12L)).thenReturn(Optional.of(auto));

        RegimeIvaVeicoloRequest request = new RegimeIvaVeicoloRequest(
            ProvenienzaAcquisto.PRIVATO,
            TrattamentoIva.REGIME_MARGINE,
            MetodoMargine.DA_VERIFICARE,
            StatoVerificaIva.VALIDATO,
            null,
            "Atto di acquisto del 10/12/2026",
            null
        );

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
            () -> service.salvaRegimeVeicolo(12L, request));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, exception.getStatusCode());
        verify(regimiVeicoli, never()).save(any());
    }

    @Test
    void consenteDocumentoRicevutaManualeConRiferimentoProbatorio() {
        Auto auto = new Auto(); auto.setId(12L);
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(54L); documento.setTipo(DocumentoAmministrativo.Tipo.RICEVUTA);
        when(autoRepository.findById(12L)).thenReturn(Optional.of(auto));
        when(documenti.findById(54L)).thenReturn(Optional.of(documento));
        when(regimiVeicoli.findByAutoId(12L)).thenReturn(Optional.empty());
        when(regimiVeicoli.save(any(RegimeIvaVeicolo.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.salvaRegimeVeicolo(12L, new RegimeIvaVeicoloRequest(
            ProvenienzaAcquisto.PRIVATO, TrattamentoIva.REGIME_MARGINE, MetodoMargine.GLOBALE,
            StatoVerificaIva.DA_VERIFICARE, 54L, "Ricevuta privata firmata del 12/12/2026",
            "Documento manuale; provenienza da verificare"));

        assertEquals(54L, response.documentoAcquistoId());
        assertEquals(StatoVerificaIva.DA_VERIFICARE, response.statoVerifica());
        verify(regimiVeicoli).save(any(RegimeIvaVeicolo.class));
    }

    @Test
    void consenteDiSalvareUnaClassificazioneAncoraDaVerificare() {
        Auto auto = new Auto();
        auto.setId(12L);
        auto.setTarga("AB123CD");
        auto.setMarca("Fiat");
        auto.setModello("Panda");
        when(autoRepository.findById(12L)).thenReturn(Optional.of(auto));
        when(regimiVeicoli.findByAutoId(12L)).thenReturn(Optional.empty());
        when(regimiVeicoli.save(any(RegimeIvaVeicolo.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));

        RegimeIvaVeicoloRequest request = new RegimeIvaVeicoloRequest(
            ProvenienzaAcquisto.DA_VERIFICARE,
            TrattamentoIva.DA_VERIFICARE,
            MetodoMargine.DA_VERIFICARE,
            StatoVerificaIva.DA_VERIFICARE,
            null,
            null,
            "Documentazione da sottoporre al commercialista"
        );

        var response = service.salvaRegimeVeicolo(12L, request);

        assertEquals(12L, response.autoId());
        assertEquals(StatoVerificaIva.DA_VERIFICARE, response.statoVerifica());
        assertEquals(TrattamentoIva.DA_VERIFICARE, response.trattamento());
        assertNull(response.validatoIl());
        verify(regimiVeicoli).save(any(RegimeIvaVeicolo.class));
    }
}
