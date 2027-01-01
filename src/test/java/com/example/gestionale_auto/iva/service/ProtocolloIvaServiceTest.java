package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProtocolloIvaServiceTest {
    @Mock ConfigurazioneIvaRepository configurazioni;
    @Mock RegistrazioneIvaRepository registrazioni;
    @Mock OperazioneMargineIvaRepository operazioniMargine;
    @InjectMocks ProtocolloIvaService service;

    @Test
    void assegnaProgressivoSeparatoAcquistiPerAnno() {
        when(configurazioni.findByIdForUpdate(1L)).thenReturn(Optional.of(new ConfigurazioneIva()));
        RegistrazioneIva precedente = new RegistrazioneIva();
        precedente.setNumeroProtocollo(12L);
        when(registrazioni.findTopByRegistroProtocolloAndAnnoProtocolloOrderByNumeroProtocolloDesc("ACQUISTI", 2026))
            .thenReturn(Optional.of(precedente));
        RegistrazioneIva nuova = new RegistrazioneIva();
        nuova.setDirezione(RegistrazioneIva.Direzione.ACQUISTO);
        nuova.setDataRegistrazione(LocalDate.of(2026, 12, 27));

        service.assegna(nuova);

        assertEquals("ACQUISTI", nuova.getRegistroProtocollo());
        assertEquals(2026, nuova.getAnnoProtocollo());
        assertEquals(13L, nuova.getNumeroProtocollo());
    }

    @Test
    void assegnaProgressivoSeparatoVenditeConResetAnnuale() {
        when(configurazioni.findByIdForUpdate(1L)).thenReturn(Optional.of(new ConfigurazioneIva()));
        when(registrazioni.findTopByRegistroProtocolloAndAnnoProtocolloOrderByNumeroProtocolloDesc("VENDITE", 2027))
            .thenReturn(Optional.empty());
        RegistrazioneIva nuova = new RegistrazioneIva();
        nuova.setDirezione(RegistrazioneIva.Direzione.VENDITA);
        nuova.setDataRegistrazione(LocalDate.of(2027, 1, 2));

        service.assegna(nuova);

        assertEquals("VENDITE", nuova.getRegistroProtocollo());
        assertEquals(2027, nuova.getAnnoProtocollo());
        assertEquals(1L, nuova.getNumeroProtocollo());
    }

    @Test
    void assegnaProgressivoMargineEConservaIlNumeroAlSecondoPassaggio() {
        when(configurazioni.findByIdForUpdate(1L)).thenReturn(Optional.of(new ConfigurazioneIva()));
        when(operazioniMargine.findTopByAnnoProtocolloOrderByNumeroProtocolloDesc(2026)).thenReturn(Optional.empty());
        OperazioneMargineIva nuova = new OperazioneMargineIva();
        nuova.setDataOperazione(LocalDate.of(2026, 7, 1));

        service.assegna(nuova);
        service.assegna(nuova);

        assertEquals(2026, nuova.getAnnoProtocollo());
        assertEquals(1L, nuova.getNumeroProtocollo());
        verify(configurazioni, times(1)).findByIdForUpdate(1L);
        verify(operazioniMargine, times(1)).findTopByAnnoProtocolloOrderByNumeroProtocolloDesc(2026);
    }

    @Test
    void nonRiutilizzaIlNumeroDiUnaRegistrazioneGiaProtocollata() {
        RegistrazioneIva esistente = new RegistrazioneIva();
        esistente.setNumeroProtocollo(41L);
        esistente.setAnnoProtocollo(2026);
        esistente.setRegistroProtocollo("VENDITE");

        service.assegna(esistente);

        assertEquals(41L, esistente.getNumeroProtocollo());
        verifyNoInteractions(configurazioni, registrazioni);
    }

    @Test
    void bloccaRegistrazioneConDataAntecedenteAllUltimoProtocolloDelRegistro() {
        when(configurazioni.findByIdForUpdate(1L)).thenReturn(Optional.of(new ConfigurazioneIva()));
        RegistrazioneIva precedente = new RegistrazioneIva();
        precedente.setDataRegistrazione(LocalDate.of(2026, 12, 20));
        precedente.setNumeroProtocollo(18L);
        when(registrazioni.findTopByRegistroProtocolloAndAnnoProtocolloOrderByDataRegistrazioneDescNumeroProtocolloDesc(
                "ACQUISTI", 2026)).thenReturn(Optional.of(precedente));
        RegistrazioneIva nuova = new RegistrazioneIva();
        nuova.setDirezione(RegistrazioneIva.Direzione.ACQUISTO);
        nuova.setDataRegistrazione(LocalDate.of(2026, 12, 19));

        org.springframework.web.server.ResponseStatusException error =
            org.junit.jupiter.api.Assertions.assertThrows(
                org.springframework.web.server.ResponseStatusException.class, () -> service.assegna(nuova));

        assertEquals(409, error.getStatusCode().value());
        verify(registrazioni, never()).findTopByRegistroProtocolloAndAnnoProtocolloOrderByNumeroProtocolloDesc(
            "ACQUISTI", 2026);
    }

}
