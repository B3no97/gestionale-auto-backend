package com.example.gestionale_auto.iva.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;\nimport static org.junit.jupiter.api.Assertions.assertNull;\nimport java.util.List;\nimport com.example.gestionale_auto.iva.model.RegolaClassificazioneIva;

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

    @Test void usaSoloPatternAttiviCompatibiliConPivaDescrizioneDirezioneENatura() {
        RegolaClassificazioneIva active = rule(RegolaClassificazioneIva.Stato.ATTIVA, "IT01234567890", "RICAMBIO", "SPESA_RIPARAZIONE_MARGINE");
        assertEquals("RIPARAZIONI", ClassificazioneEconomicaPreview.categoriaDaRegole(
            List.of(active), "IT 012.345.67890", "ACQUISTO", null, "Ricàmbio filtro olio"));
        assertNull(ClassificazioneEconomicaPreview.categoriaDaRegole(
            List.of(active), "IT99999999999", "ACQUISTO", null, "Ricambio filtro olio"));
        active.setStato(RegolaClassificazioneIva.Stato.BOZZA);
        assertNull(ClassificazioneEconomicaPreview.categoriaDaRegole(
            List.of(active), "IT01234567890", "ACQUISTO", null, "Ricambio filtro olio"));
    }

    @Test void nonApplicaPatternAttiviInConflitto() {
        RegolaClassificazioneIva repair = rule(RegolaClassificazioneIva.Stato.ATTIVA, "IT01234567890", "RICAMBIO", "SPESA_RIPARAZIONE_MARGINE");
        RegolaClassificazioneIva accessory = rule(RegolaClassificazioneIva.Stato.ATTIVA, "IT01234567890", "RICAMBIO", "SPESA_ACCESSORIA_MARGINE");
        assertNull(ClassificazioneEconomicaPreview.categoriaDaRegole(
            List.of(repair, accessory), "IT01234567890", "ACQUISTO", null, "Ricambio filtro olio"));
    }

    private RegolaClassificazioneIva rule(RegolaClassificazioneIva.Stato state, String piva, String description, String classification) {
        RegolaClassificazioneIva rule = new RegolaClassificazioneIva();
        rule.setStato(state); rule.setPivaFornitore(piva); rule.setDescrizioneContiene(description);
        rule.setDirezione("ACQUISTO"); rule.setClassificazione(classification);
        return rule;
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
