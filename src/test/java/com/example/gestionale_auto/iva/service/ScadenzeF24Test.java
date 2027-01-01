package com.example.gestionale_auto.iva.service;

import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ScadenzeF24Test {
    @Test
    void spostaSabatoAllaPrimaGiornataLavorativa() {
        assertEquals(LocalDate.of(2026, 5, 18),
            ScadenzeF24.prossimoGiornoLavorativo(LocalDate.of(2026, 5, 16)));
    }

    @Test
    void spostaDomenicaAllaPrimaGiornataLavorativa() {
        assertEquals(LocalDate.of(2026, 12, 28),
            ScadenzeF24.prossimoGiornoLavorativo(LocalDate.of(2026, 12, 27)));
    }

    @Test
    void saltaFestivitaNazionaliEWeekendConsecutivi() {
        assertEquals(LocalDate.of(2026, 12, 28),
            ScadenzeF24.prossimoGiornoLavorativo(LocalDate.of(2026, 12, 25)));
        assertEquals(LocalDate.of(2027, 1, 4),
            ScadenzeF24.prossimoGiornoLavorativo(LocalDate.of(2027, 1, 1)));
    }

    @Test
    void saltaLunediDiPasqua() {
        assertEquals(LocalDate.of(2027, 3, 30),
            ScadenzeF24.prossimoGiornoLavorativo(LocalDate.of(2027, 3, 29)));
    }

    @Test
    void nonModificaUnaScadenzaInGiornoFeriale() {
        assertEquals(LocalDate.of(2026, 12, 16),
            ScadenzeF24.prossimoGiornoLavorativo(LocalDate.of(2026, 12, 16)));
    }
}
