package com.example.gestionale_auto.iva.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClassificazioneEconomicaPreviewTest {
    @Test void classificaVeicoliN5ENonN5() {
        assertEquals("VEICOLO_N5", ClassificazioneEconomicaPreview.categoria("N5", "cessione autovettura"));
        assertEquals("VEICOLO_NON_N5", ClassificazioneEconomicaPreview.categoria("", "acquisto veicolo usato"));
    }

    @Test void classificaRiparazioniEAccessorie() {
        assertEquals("RIPARAZIONI", ClassificazioneEconomicaPreview.categoria("", "manodopera officina e ricambi"));
        assertEquals("SPESE_ACCESSORIE", ClassificazioneEconomicaPreview.categoria("", "spese accessorie trasporto"));
    }

    @Test void nonForzaCategoriaQuandoDescrizioniSonoMisteOSconosciute() {
        assertEquals("MISTO_DA_VERIFICARE", ClassificazioneEconomicaPreview.categoria("", "riparazione e trasporto"));
        assertEquals("SERVIZI_GENERALI_DA_VERIFICARE", ClassificazioneEconomicaPreview.categoria("", "consulenza amministrativa"));
    }

    @Test void separaNoteAccontiPermuteExportEReverse() {
        assertEquals("NOTE_CREDITO_DEBITO", ClassificazioneEconomicaPreview.tipologiaSpeciale("TD04", null));
        assertEquals("ACCONTI", ClassificazioneEconomicaPreview.tipologiaSpeciale("TD02", null));
        assertEquals("PERMUTE", ClassificazioneEconomicaPreview.tipologiaSpeciale("PERMUTA", null));
        assertEquals("EXPORT_NON_IMPONIBILE", ClassificazioneEconomicaPreview.tipologiaSpeciale(null, "N3.1"));
        assertEquals("UE_EXTRAUE_REVERSE", ClassificazioneEconomicaPreview.tipologiaSpeciale("TD18", null));
        assertEquals("REVERSE_CHARGE", ClassificazioneEconomicaPreview.tipologiaSpeciale(null, "N6.1"));
    }
}
