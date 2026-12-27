package com.example.gestionale_auto.iva.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import java.util.List;
import com.example.gestionale_auto.iva.model.RegolaClassificazioneIva;

class ClassificazioneEconomicaPreviewTest {
    @Test void riconoscePraticheDaFornitoreEDescrizioniAggregateAncheConNatureMiste() {
        var result = ClassificazioneEconomicaPreview.classificaDocumento(
            "Agenzia Servizi Automobilistici Srl",
            "Emolumenti PRA e diritti di segreteria; visura; imposta provinciale trascrizione; spese pratica",
            List.of("N1", "22"));
        assertEquals("PRATICHE_TRASFERIMENTO", result.categoria());
        assertEquals(false, result.conflitto());
    }

    @Test void categorieGeneraliSpecificheRestanoDistinte() {
        assertEquals("STAMPANTE", ClassificazioneEconomicaPreview.classificaDocumento(
            "Office Service Srl", "Fornitura stampante multifunzione e toner", List.of("")).categoria());
        assertEquals("COMMERCIALISTA", ClassificazioneEconomicaPreview.classificaDocumento(
            "Studio tributario Rossi", "Tenuta contabilità e consulenza fiscale", List.of("N4")).categoria());
        assertEquals("LAVAGGI_CARD", ClassificazioneEconomicaPreview.classificaDocumento(
            "Wash Card Italia", "Ricarica card lavaggi auto", List.of("")).categoria());
        assertEquals("PASTO", ClassificazioneEconomicaPreview.classificaDocumento(
            "Ristorante", "Pasto e servizio ristorazione", List.of("")).categoria());
    }

    @Test void classificaVeicoliN5ENonN5() {
        assertEquals("VEICOLO_N5", ClassificazioneEconomicaPreview.categoria("N5", "cessione autovettura"));
        assertEquals("VEICOLO_NON_N5", ClassificazioneEconomicaPreview.categoria("", "acquisto veicolo usato"));
    }

    @Test void riconosceCategorieEconomichePerRiga() {
        assertEquals("RICAMBI_RIPARAZIONI", ClassificazioneEconomicaPreview.categoria("", "Filtro olio ricambio auto"));
        assertEquals("PRATICHE_TRASFERIMENTO", ClassificazioneEconomicaPreview.categoria("", "Diritti passaggio di proprietà autovettura"));
        assertEquals("CARBURANTE", ClassificazioneEconomicaPreview.categoria("", "Gasolio autotrazione"));
        assertEquals("STAMPANTE", ClassificazioneEconomicaPreview.categoria("", "Toner stampante"));
        assertEquals("COMMERCIALISTA", ClassificazioneEconomicaPreview.categoria("", "Tenuta contabilità"));
        assertEquals("LAVAGGI_CARD", ClassificazioneEconomicaPreview.categoria("", "Card lavaggio auto"));
        assertEquals("PASTO", ClassificazioneEconomicaPreview.categoria("", "Pranzo ristorante"));
    }

    @Test void additiviELubrificantiNonSonoCarburante() {
        assertEquals("RICAMBI_RIPARAZIONI", ClassificazioneEconomicaPreview.categoria("", "Additivo diesel"));
        assertEquals("RICAMBI_RIPARAZIONI", ClassificazioneEconomicaPreview.categoria("", "AdBlue"));
        assertEquals("RICAMBI_RIPARAZIONI", ClassificazioneEconomicaPreview.categoria("", "Olio motore"));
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
        assertEquals("RICAMBI_RIPARAZIONI", ClassificazioneEconomicaPreview.categoriaDaRegole(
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
        assertEquals("CONFLITTO_CLASSIFICAZIONE", ClassificazioneEconomicaPreview.categoriaDaRegole(
            List.of(repair, accessory), "IT01234567890", "ACQUISTO", null, "Ricambio filtro olio"));
    }


    @Test void classificaDocumentoInteroIndipendentementeDaN1N4E22() {
        var practice = ClassificazioneEconomicaPreview.classificaDocumento(
            "Agenzia pratiche auto", "Diritti PRA N1; emolumenti Motorizzazione 22%; servizio voltura N4",
            List.of("N1", "N4", ""));
        assertEquals("PRATICHE_TRASFERIMENTO", practice.categoria());
        assertEquals(false, practice.conflitto());

        var subito = ClassificazioneEconomicaPreview.classificaDocumento(
            "Subito", "Pacchetto annunci auto; rinnovo visibilità; promozione inserzioni",
            List.of("", "N1", ""));
        assertEquals("PUBBLICITA_SUBITO", subito.categoria());

        var cassa = ClassificazioneEconomicaPreview.classificaDocumento(
            "Studio commercialista", "Consulenza fiscale; contributo cassa previdenziale 22%; tenuta contabilità",
            List.of("", "N1"));
        assertEquals("COMMERCIALISTA", cassa.categoria());

        var repair = ClassificazioneEconomicaPreview.classificaDocumento(
            "Fornitore ricambi", "Filtro olio; pastiglie freno; manodopera officina; pneumatici; materiale consumo auto",
            List.of("", "N1", "22"));
        assertEquals("RICAMBI_RIPARAZIONI", repair.categoria());
    }

    @Test void evidenzeEconomicheConflittualiRestanoDaVerificare() {
        var result = ClassificazioneEconomicaPreview.classificaDocumento(
            "Fornitore servizi", "Stampante multifunzione e servizio autolavaggio", List.of());
        assertEquals(true, result.conflitto());
        assertEquals("CONFLITTO_CLASSIFICAZIONE", result.categoria());
    }

    @Test void conflittiTraCategorieSpecificheNonVengonoRisoltiPerCaso() {
        var result = ClassificazioneEconomicaPreview.classificaDocumento(
            "Fornitore servizi", "Acquisto toner stampante e servizio autolavaggio",
            List.of("", "N1"));
        assertEquals(true, result.conflitto());
        assertEquals("CONFLITTO_CLASSIFICAZIONE", result.categoria());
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
