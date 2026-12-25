package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.dto.RegimeIvaVeicoloRequest;
import com.example.gestionale_auto.iva.dto.ConfigurazioneIvaRequest;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.ConfigurazioneIvaRepository;
import com.example.gestionale_auto.iva.repository.ConfigurazioneIvaVersioneRepository;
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
    private ConfigurazioneIvaVersioneRepository versioni;
    private OperazioneMargineIvaRepository operazioniMargine;
    private RegimeIvaVeicoloRepository regimiVeicoli;
    private AutoRepository autoRepository;
    private DocumentoAmministrativoRepository documenti;
    private GestioneIvaService service;

    @BeforeEach
    void setUp() {
        configurazioni = mock(ConfigurazioneIvaRepository.class);
        versioni = mock(ConfigurazioneIvaVersioneRepository.class);
        operazioniMargine = mock(OperazioneMargineIvaRepository.class);
        regimiVeicoli = mock(RegimeIvaVeicoloRepository.class);
        autoRepository = mock(AutoRepository.class);
        documenti = mock(DocumentoAmministrativoRepository.class);
        service = new GestioneIvaService(configurazioni, versioni, operazioniMargine, regimiVeicoli, autoRepository, documenti);
    }

    @Test
    void consenteMetodoMargineGlobaleConRegimeMistoConfermato() {
        when(configurazioni.findById(1L)).thenReturn(Optional.empty());
        when(versioni.findFirstByOrderByValidaDalDesc()).thenReturn(Optional.empty());
        when(versioni.findByValidaDal(java.time.LocalDate.of(2027, 1, 1))).thenReturn(Optional.empty());
        when(versioni.save(any(ConfigurazioneIvaVersione.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
        when(configurazioni.save(any(ConfigurazioneIva.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.salvaConfigurazione(new ConfigurazioneIvaRequest(
            "02774460204",
            ConfigurazioneIva.RegimeFiscale.MISTO,
            MetodoMargine.GLOBALE,
            PeriodicitaIva.MENSILE,
            StatoConfigurazioneIva.CONFERMATA,
            java.time.LocalDate.of(2027, 1, 1),
            "Regime misto da applicare in base alla provenienza dei veicoli",
            null,
            null
        ));

        assertEquals(ConfigurazioneIva.RegimeFiscale.MISTO, response.regimeFiscale());
        assertEquals(MetodoMargine.GLOBALE, response.metodoMargine());
        assertEquals(StatoConfigurazioneIva.CONFERMATA, response.stato());
    }

    @Test
    void nonConfermaMetodoAnaliticoSenzaRiferimentoAllOpzione() {
        ConfigurazioneIvaRequest request = new ConfigurazioneIvaRequest(
            "02774460204",
            ConfigurazioneIva.RegimeFiscale.MARGINE,
            MetodoMargine.ANALITICO,
            PeriodicitaIva.MENSILE,
            StatoConfigurazioneIva.CONFERMATA,
            java.time.LocalDate.of(2027, 1, 1),
            null,
            null,
            null
        );

        assertThrows(ResponseStatusException.class, () -> service.salvaConfigurazione(request));
        verify(configurazioni, never()).save(any());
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
