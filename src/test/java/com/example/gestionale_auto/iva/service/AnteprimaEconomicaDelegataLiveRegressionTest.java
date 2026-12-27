package com.example.gestionale_auto.iva.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class AnteprimaEconomicaDelegataLiveRegressionTest {
    private static final String PIVA_ANONIMA = "IT00000000000";

    /*
     * Fixture aggregata anonimizzata Q3. Le righe sono una ripartizione sintetica
     * dei totali di categoria noti: non rappresentano importi di singole fatture.
     * I vincoli verificati sono la partizione documentale, i totali per categoria
     * noti e la quadratura complessiva con l'aggregato IVA Q3.
     */
    @Test
    void fixtureQ3Riconcilia50Documenti66RiepiloghiCategorieEImporti() {
        List<Draft> drafts = new ArrayList<>();
        long id = 1;

        // N5: 10 documenti, imponibile/totale 34.390,00, IVA zero.
        for (int i = 0; i < 10; i++)
            add(drafts, id++, "VEICOLO_N5", "Acquisto veicolo usato", "N5", "3439.00", "0.00");

        // Ricambi: 9 documenti, lordo 3.466,56 e IVA 625,12.
        addSeries(drafts, id, "RIPARAZIONI", "Ricambio filtro olio", null,
            new String[]{"315.70","315.70","315.71","315.73","315.74","315.71","315.74","315.75","315.66"},
            new String[]{"69.45","69.45","69.46","69.46","69.46","69.46","69.46","69.47","69.45"});
        id += 9;

        // Pratiche: 14 documenti con 14 riepiloghi ordinari + 10 N1 + 1 N4.
        long firstPractice = id;
        addSeries(drafts, id, "SPESE_ACCESSORIE", "Pratica trasferimento ruolo ignoto", null,
            new String[]{"40.36","40.44","40.32","40.39","40.39","40.44","40.34","40.38","40.41","40.41","40.43","40.33","40.42","40.36"},
            new String[]{"8.88","8.90","8.87","8.89","8.89","8.90","8.87","8.88","8.89","8.89","8.89","8.87","8.89","8.88"});
        for (int i = 0; i < 10; i++)
            add(drafts, firstPractice + i, "SPESE_ACCESSORIE", "Pratica trasferimento acquisto", "N1", "291.48", "0.00");
        add(drafts, firstPractice + 10, "SPESE_ACCESSORIE", "Pratica trasferimento vendita cliente", "N4", "10.40", "0.00");
        id += 14;

        // Carburante: 5 documenti, lordo 625,18 e IVA 112,75.
        addSeries(drafts, id, "CARBURANTE", "Gasolio autotrazione", null,
            new String[]{"102.57","102.53","102.48","102.37","102.48"},
            new String[]{"22.57","22.56","22.55","22.52","22.55"});
        id += 5;

        // Categorie generali separate: 12 documenti, imponibile 2.192,44,
        // IVA 465,15 e lordo 2.657,59.
        long firstSubito = id;
        addSeries(drafts, id, "PUBBLICITA_SUBITO", "Pubblicità annunci Subito", null,
            new String[]{"146.27","146.15","146.40"}, new String[]{"32.18","32.15","32.21"});
        id += 3;
        long printer = id++;
        add(drafts, printer, "STAMPANTE", "Stampante e toner", null, "344.18", "75.72");
        long accountant = id++;
        add(drafts, accountant, "COMMERCIALISTA", "Commercialista tenuta contabilità", null, "1092.00", "240.24");
        long firstWash = id;
        addSeries(drafts, id, "LAVAGGI_CARD", "Card lavaggi auto", null,
            new String[]{"36.83","36.94","36.87","36.89","36.87","36.90"},
            new String[]{"8.10","8.13","8.11","8.12","8.11","8.12"});
        id += 6;
        add(drafts, id++, "PASTO", "Pasto ristorante", null, "39.64", "3.96");

        // Cinque riepiloghi N1 aggiuntivi su documenti generali già conteggiati.
        add(drafts, firstSubito, "PUBBLICITA_SUBITO", "Pubblicità annunci Subito", "N1", "11.30", "0.00");
        add(drafts, firstSubito + 1, "PUBBLICITA_SUBITO", "Pubblicità annunci Subito", "N1", "11.30", "0.00");
        add(drafts, printer, "STAMPANTE", "Stampante e toner", "N1", "11.30", "0.00");
        add(drafts, accountant, "COMMERCIALISTA", "Commercialista tenuta contabilità", "N1", "11.30", "0.00");
        add(drafts, firstWash, "LAVAGGI_CARD", "Card lavaggi auto", "N1", "11.30", "0.00");

        assertEquals(51, id);
        List<AnteprimaEconomicaDelegata.Riga> rows = materialize(drafts);
        assertEquals(66, rows.size());

        Map<String,Object> preview = AnteprimaEconomicaDelegata.genera(rows);
        Map<String,Object> totals = (Map<String,Object>) preview.get("totali");
        List<Map<String,Object>> groups = (List<Map<String,Object>>) preview.get("gruppi");
        Map<String,Integer> docsByCategory = (Map<String,Integer>) totals.get("documentiPerCategoria");

        assertEquals("Q3-DELEGATO-7", preview.get("versioneMotore"));
        assertEquals(50, ((Number) totals.get("documentiDistinti")).intValue());
        assertEquals(50, ((Number) totals.get("documenti")).intValue());
        List<Map<String,Object>> primaryTotals = (List<Map<String,Object>>) preview.get("categoriePrimarie");
        assertPrimary(primaryTotals, "PRATICHE_TRASFERIMENTO", 14, "3490.62", "124.39", "3615.01");
        assertPrimary(primaryTotals, "VEICOLI_N5", 10, "34390.00", "0.00", "34390.00");
        assertPrimary(primaryTotals, "RICAMBI_RIPARAZIONI", 9, "2841.44", "625.12", "3466.56");
        assertPrimary(primaryTotals, "CARBURANTE", 5, "512.43", "112.75", "625.18");
        assertPrimary(primaryTotals, "PASTO", 1, "39.64", "3.96", "43.60");
        assertEquals(50, primaryTotals.stream().mapToInt(x -> ((Number) x.get("documentiDistinti")).intValue()).sum());
        assertMoney("43426.93", primaryTotals.stream().map(x -> (BigDecimal) x.get("imponibileXml")).reduce(BigDecimal.ZERO, BigDecimal::add));
        assertMoney("1327.41", primaryTotals.stream().map(x -> (BigDecimal) x.get("impostaXml")).reduce(BigDecimal.ZERO, BigDecimal::add));
        assertMoney("44754.34", primaryTotals.stream().map(x -> (BigDecimal) x.get("totaleLordoXml")).reduce(BigDecimal.ZERO, BigDecimal::add));
        assertPrimary(primaryTotals, "PUBBLICITA_SUBITO", 3, "461.42", "96.54", "557.96");
        assertPrimary(primaryTotals, "STAMPANTE", 1, "355.48", "75.72", "431.20");
        assertPrimary(primaryTotals, "COMMERCIALISTA", 1, "1103.30", "240.24", "1343.54");
        assertPrimary(primaryTotals, "LAVAGGI_CARD", 6, "232.60", "48.69", "281.29");
        assertEquals(66, ((Number) totals.get("riepiloghiIva")).intValue());
        assertEquals(66, ((Number) totals.get("righeEconomiche")).intValue());
        assertEquals(0L, totals.get("documentiConCategorieMultiple"));
        assertEquals(50L, totals.get("documentiPerCategoriaSomma"));
        assertEquals(Boolean.TRUE, totals.get("categorieDocumentoDisgiunte"));
        assertEquals(Boolean.TRUE, totals.get("quadraturaImportiCoerente"));
        assertEquals(Boolean.TRUE, totals.get("quadraturaEconomicaCoerente"));
        assertEquals(Boolean.TRUE, totals.get("imponibileCompleto"));
        assertEquals(Boolean.TRUE, totals.get("impostaCompleta"));
        assertEquals(Boolean.TRUE, totals.get("totaleDocumentiCompleto"));
        assertEquals(0L, totals.get("documentiSenzaTotaleAttribuito"));

        assertEquals(10, docsByCategory.get("VEICOLI_N5"));
        assertEquals(9, docsByCategory.get("RICAMBI_RIPARAZIONI"));
        assertEquals(14, docsByCategory.get("PRATICHE_TRASFERIMENTO"));
        assertEquals(5, docsByCategory.get("CARBURANTE"));
        assertEquals(3, docsByCategory.get("PUBBLICITA_SUBITO"));
        assertEquals(1, docsByCategory.get("STAMPANTE"));
        assertEquals(1, docsByCategory.get("COMMERCIALISTA"));
        assertEquals(6, docsByCategory.get("LAVAGGI_CARD"));
        assertEquals(1, docsByCategory.get("PASTO"));

        assertCategory(groups, "RICAMBI_RIPARAZIONI", "2841.44", "625.12", "3466.56");
        assertCategory(groups, "PRATICHE_TRASFERIMENTO", "3490.62", "124.39", "3615.01");
        assertCategory(groups, "CARBURANTE", "512.43", "112.75", "625.18");
        assertCategory(groups, "VEICOLI_N5", "34390.00", "0.00", "34390.00");
        assertCategory(groups, "PUBBLICITA_SUBITO", null, "96.54", null);
        assertCategory(groups, "STAMPANTE", null, "75.72", null);
        assertCategory(groups, "COMMERCIALISTA", null, "240.24", null);
        assertCategory(groups, "LAVAGGI_CARD", null, "48.69", null);
        assertCategory(groups, "PASTO", null, "3.96", null);
        assertMoney("2192.44", sumCategory(groups, Set.of(
            "PUBBLICITA_SUBITO","STAMPANTE","COMMERCIALISTA","LAVAGGI_CARD","PASTO"), "imponibileXml"));
        assertMoney("465.15", sumCategory(groups, Set.of(
            "PUBBLICITA_SUBITO","STAMPANTE","COMMERCIALISTA","LAVAGGI_CARD","PASTO"), "impostaXml"));
        assertMoney("2657.59", sumCategory(groups, Set.of(
            "PUBBLICITA_SUBITO","STAMPANTE","COMMERCIALISTA","LAVAGGI_CARD","PASTO"), "totaleLordoXml"));

        assertMoney("43426.93", totals.get("imponibileEconomicoAttribuito"));
        assertMoney("1327.41", totals.get("impostaEconomicaAttribuita"));
        assertMoney("1327.41", totals.get("ivaXml"));
        assertMoney("44754.34", totals.get("totaleLordoEconomicoAttribuito"));
        assertMoney("44754.34", totals.get("totaleDocumentiUnivoci"));
        assertMoney("0.00", totals.get("differenzaLordoDocumentiRiepiloghi"));
        assertMoney("412.50", totals.get("creditoPotenzialeNonValidato"));
        assertMoney("914.91", totals.get("creditoSospeso"));
        assertEquals(Boolean.FALSE, preview.get("applicato"));
        assertEquals(Boolean.FALSE, preview.get("validazioneFiscaleEseguita"));
    }

    @Test
    void additivoNonAlimentaIlGruppoCarburante() {
        List<AnteprimaEconomicaDelegata.Riga> rows = List.of(
            new AnteprimaEconomicaDelegata.Riga(1L, "MATERIALI_CONSUMO", "Additivo diesel", "ACQUISTO", null,
                new BigDecimal("100.00"), new BigDecimal("22.00"), null, false, false, false, false,
                false, false, false, PIVA_ANONIMA, "1:RIEPILOGO:0"),
            new AnteprimaEconomicaDelegata.Riga(2L, "CARBURANTE", "Gasolio autotrazione", "ACQUISTO", null,
                new BigDecimal("100.00"), new BigDecimal("22.00"), null, false, false, false, false,
                false, false, false, PIVA_ANONIMA, "2:RIEPILOGO:0"));
        Map<String,Object> preview = AnteprimaEconomicaDelegata.genera(rows);
        Set<String> categories = new HashSet<>();
        for (Map<String,Object> group : (List<Map<String,Object>>) preview.get("gruppi"))
            categories.add((String) group.get("categoria"));
        assertTrue(categories.contains("MATERIALI_CONSUMO"));
        assertTrue(categories.contains("CARBURANTE"));
    }

    private record Draft(long documentId, String category, String description, String nature,
            BigDecimal taxable, BigDecimal vat, String summaryKey) {}

    private static void add(List<Draft> rows, long documentId, String category, String description,
            String nature, String taxable, String vat) {
        rows.add(new Draft(documentId, category, description, nature, new BigDecimal(taxable),
            new BigDecimal(vat), documentId + ":RIEPILOGO:" + rows.size()));
    }

    private static void addSeries(List<Draft> rows, long firstId, String category, String description,
            String nature, String[] taxable, String[] vat) {
        assertEquals(taxable.length, vat.length);
        for (int i = 0; i < taxable.length; i++)
            add(rows, firstId + i, category, description, nature, taxable[i], vat[i]);
    }

    private static List<AnteprimaEconomicaDelegata.Riga> materialize(List<Draft> drafts) {
        Map<Long,BigDecimal> grossByDocument = new HashMap<>();
        for (Draft row : drafts)
            grossByDocument.merge(row.documentId(), row.taxable().add(row.vat()), BigDecimal::add);
        Set<Long> totalAssigned = new HashSet<>();
        List<AnteprimaEconomicaDelegata.Riga> rows = new ArrayList<>();
        for (Draft row : drafts) {
            BigDecimal documentTotal = totalAssigned.add(row.documentId()) ? grossByDocument.get(row.documentId()) : null;
            rows.add(new AnteprimaEconomicaDelegata.Riga(row.documentId(), row.category(), row.description(),
                "ACQUISTO", row.nature(), row.taxable(), row.vat(), documentTotal,
                false, false, false, false, false, false, false, PIVA_ANONIMA, row.summaryKey()));
        }
        return rows;
    }

    private static void assertCategory(List<Map<String,Object>> groups, String category,
            String taxable, String vat, String gross) {
        if (taxable != null) assertMoney(taxable, sumCategory(groups, Set.of(category), "imponibileXml"));
        assertMoney(vat, sumCategory(groups, Set.of(category), "impostaXml"));
        if (gross != null) assertMoney(gross, sumCategory(groups, Set.of(category), "totaleLordoXml"));
    }

    private static void assertPrimary(List<Map<String,Object>> categories, String category, int documents,
            String taxable, String vat, String gross) {
        Map<String,Object> row = categories.stream().filter(x -> category.equals(x.get("categoria"))).findFirst().orElseThrow();
        assertEquals(documents, ((Number) row.get("documentiDistinti")).intValue());
        assertMoney(taxable, row.get("imponibileXml"));
        assertMoney(vat, row.get("impostaXml"));
        assertMoney(gross, row.get("totaleLordoXml"));
        assertEquals(Boolean.TRUE, row.get("soloCategoriaPrimaria"));
    }

    private static BigDecimal sumCategory(List<Map<String,Object>> groups, Set<String> categories, String field) {
        return groups.stream().filter(g -> categories.contains(g.get("categoria")))
            .map(g -> (BigDecimal) g.get(field)).filter(Objects::nonNull)
            .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2);
    }

    private static void assertMoney(String expected, Object actual) {
        assertEquals(new BigDecimal(expected), ((BigDecimal) actual).setScale(2));
    }
}
