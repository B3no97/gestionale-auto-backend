package com.example.gestionale_auto.iva.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClassificazioneEconomicaPreviewTest {
    @Test void classificaVeicoliN5ENonN5() {
        assertEquals("VEICOLO_N5", ClassificazioneEconomicaPreview.categoria("N5", "cessione autovettura"));
        assertEquals("VEICOLO_NON_N5", ClassificazioneEconomicaPreview.categoria("", "acquisto veicolo usato"));
    }

    @Test void riconosceCategorieEconomichePerRiga() {
        assertEquals("RIPARAZIONI", ClassificazioneEconomicaPreview.categoria("", "Filtro olio ricambio auto"));
        assertEquals("PRATICHE_TRASFERIMENTO", ClassificazioneEconomicaPreview.categoria("", "Diritti passaggio di proprietà autovettura"));
        assertEquals("CARBURANTE", ClassificazioneEconomicaPreview.categoria("", "Gasolio autotrazione"));
        assertEquals("STAMPANTE", ClassificazioneEconomicaPreview.categoria("", "Toner stampante"));
        assertEquals("COMMERCIALISTA", ClassificazioneEconomicaPreview.categoria("", "Tenuta contabilità"));
        assertEquals("LAVAGGI_CARD", ClassificazioneEconomicaPreview.categoria("", "Card lavaggio auto"));
        assertEquals("PASTO", ClassificazioneEconomicaPreview.categoria("", "Pranzo ristorante"));
    }

    @Test void additiviELubrificantiNonSonoCarburante() {
        assertEquals("MATERIALI_CONSUMO", ClassificazioneEconomicaPreview.categoria("", "Additivo diesel"));
        assertEquals("MATERIALI_CONSUMO", ClassificazioneEconomicaPreview.categoria("", "AdBlue"));
        assertEquals("MATERIALI_CONSUMO", ClassificazioneEconomicaPreview.categoria("", "Olio motore"));
    }

    @Test void categorieGeneraliRestanoDistinte() {
        assertEquals("SPESE_ACCESSORIE", ClassificazioneEconomicaPreview.categoria("", "Trasporto documenti"));
        assertEquals("ALTRI_SERVIZI_GENERALI", ClassificazioneEconomicaPreview.categoria("", "Consulenza amministrativa"));
        assertEquals("SERVIZI_GENERALI_DA_VERIFICARE", ClassificazioneEconomicaPreview.categoria("", ""));
    }

    @Test void normalizzaPivaEDescrizioni() {
        assertEquals("IT01234567890", ClassificazioneEconomicaPreview.normalizzaPartitaIva("IT 012.345.67890"));
        assertEquals("RICAMBIO AUTO", ClassificazioneEconomicaPreview.normalizzaDescrizione("Ricàmbio   auto"));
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
