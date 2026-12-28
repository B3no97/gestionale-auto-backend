package com.example.gestionale_auto.iva.service;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class AnteprimaEconomicaDelegataTest {
    private static BigDecimal b(String v) { return new BigDecimal(v); }

    @Test
    void classificaSeparatamenteLeCategorieEconomicheQ3DaiDescrittoriXml() {
        assertEquals("PUBBLICITA_SUBITO", ClassificazioneEconomicaPreview.categoria(null, "Pubblicità annunci Subito"));
        assertEquals("STAMPANTE", ClassificazioneEconomicaPreview.categoria(null, "Stampante e toner"));
        assertEquals("COMMERCIALISTA", ClassificazioneEconomicaPreview.categoria(null, "Commercialista tenuta contabilità"));
        assertEquals("LAVAGGI_CARD", ClassificazioneEconomicaPreview.categoria(null, "Card lavaggi auto"));
        assertEquals("CARBURANTE", ClassificazioneEconomicaPreview.categoria(null, "Rifornimento carburante"));
        assertEquals("PASTO", ClassificazioneEconomicaPreview.categoria(null, "Pasto ristorante"));
        assertEquals("PRATICHE_TRASFERIMENTO", ClassificazioneEconomicaPreview.categoria(null, "Pratica passaggio proprietà acquisto"));
    }

    @Test
    void fixtureCategorieEconomicheVerificaLeClassificazioniEIVA() {
        // Fixture classificatoria parziale: la quadratura completa dei 50 documenti e 66 riepiloghi
        // è verificata da AnteprimaEconomicaDelegataLiveRegressionTest.
        List<AnteprimaEconomicaDelegata.Riga> rows = new ArrayList<>();
        long id = 1;
        for (int i=0;i<10;i++) rows.add(r(id++,"VEICOLO_N5","acquisto veicolo N5","N5","0.00",null,"VEICOLO",null));
        for (int i=0;i<9;i++) rows.add(r(id++,"RIPARAZIONI","ricambi riparazione officina",null,
            share("625.12",9,i),"", "RIPARAZIONI", share("3466.56",9,i)));
        // 14 pratiche: imponibili neutrali N1/N4 e tre prestazioni agenzia ordinarie.
        for (int i=0;i<10;i++) rows.add(r(id++,"PRATICHE_TRASFERIMENTO","pratica trasferimento acquisto", "N1",
            "0.00",null,"PRATICHE",share("2914.80",10,i)));
        rows.add(r(id++,"PRATICHE_TRASFERIMENTO","pratica trasferimento vendita cliente","N4","0.00",null,
            "PRATICHE","10.40"));
        for (int i=0;i<3;i++) rows.add(r(id++,"PRATICHE_TRASFERIMENTO","prestazione agenzia trasferimento",null,
            share("124.39",3,i),null,"AGENZIA",share("689.81",3,i)));
        for (int i=0;i<3;i++) rows.add(r(id++,"PUBBLICITA_SUBITO","pubblicita Subito",null,
            share("96.54",3,i),null,"PUBBLICITA",null));
        rows.add(r(id++,"STAMPANTE","stampante",null,"75.72",null,"STAMPANTE",null));
        rows.add(r(id++,"COMMERCIALISTA","commercialista",null,"240.24",null,"COMMERCIALISTA",null));
        for (int i=0;i<6;i++) rows.add(r(id++,"LAVAGGI_CARD","lavaggio card voucher",null,
            share("48.69",6,i),null,"LAVAGGI",null));
        for (int i=0;i<5;i++) rows.add(r(id++,"CARBURANTE","carburante",null,
            share("112.75",5,i),null,"CARBURANTE",null));
        rows.add(r(id,"PASTO","pasto",null,"3.96",null,"PASTO",null));

        // 16 riepiloghi IVA aggiuntivi sugli stessi documenti: non devono diventare 16 documenti.
        for (int i=0;i<16;i++) {
            AnteprimaEconomicaDelegata.Riga original = rows.get(i);
            rows.add(new AnteprimaEconomicaDelegata.Riga(original.documentoId(), original.categoria(),
                original.descrizione(), original.direzione(), original.natura(), BigDecimal.ZERO,
                BigDecimal.ZERO, null, false, false, false, false, false, false, false));
        }
        Map<String,Object> preview = AnteprimaEconomicaDelegata.genera(rows);
        assertEquals("Q3-DELEGATO-8", preview.get("versioneMotore"));
        assertEquals("2026-12-28.28", preview.get("versioneContratto"));
        assertEquals(50, ((Map<?,?>)preview.get("totali")).get("documenti"));
        assertEquals(50, ((Map<?,?>)preview.get("totali")).get("documentiDistinti"));
        assertEquals(66, ((Map<?,?>)preview.get("totali")).get("riepiloghiIva"));
        assertEquals(0L, ((Map<?,?>)preview.get("totali")).get("documentiConCategorieMultiple"));
        assertEquals(Boolean.FALSE, preview.get("applicato"));
        assertEquals(Boolean.FALSE, preview.get("validazioneFiscaleEseguita"));
        assertEquals(5, ((List<?>)preview.get("campione5")).size());
        for (Map<String,Object> sample : (List<Map<String,Object>>)preview.get("campione5")) {
            assertNotNull(sample.get("effettoCredito"));
            assertNotNull(sample.get("effettoMargine"));
        }
        List<String> sampleCategories = ((List<Map<String,Object>>)preview.get("campione5")).stream()
            .map(s -> (String)s.get("categoria")).toList();
        assertEquals(List.of("VEICOLI_N5","RICAMBI_RIPARAZIONI","PRATICHE_TRASFERIMENTO",
            "PUBBLICITA_SUBITO","CARBURANTE"), sampleCategories);
        Map<String,Map<?,?>> byCategory = new HashMap<>();
        for (Object value : (List<?>)preview.get("gruppi")) {
            Map<?,?> g=(Map<?,?>)value; byCategory.put((String)g.get("categoria")+"|"+g.get("sottogruppo"),g);
        }
        assertGroup(byCategory,"VEICOLI_N5|VEICOLO_MARGINE_GLOBALE",10,"0.00");
        assertGroup(byCategory,"RICAMBI_RIPARAZIONI|COLLEGAMENTO_NON_PROVATO",9,"625.12");
        assertGroup(byCategory,"PUBBLICITA_SUBITO|ORDINARIO_FUORI_MARGINE",3,"96.54");
        assertGroup(byCategory,"STAMPANTE|ORDINARIO_FUORI_MARGINE",1,"75.72");
        assertGroup(byCategory,"COMMERCIALISTA|ORDINARIO_FUORI_MARGINE",1,"240.24");
        assertGroup(byCategory,"LAVAGGI_CARD|ORDINARIO_CONDIZIONATO_VOUCHER",6,"48.69");
        assertGroup(byCategory,"PASTO|ECCEZIONE",1,"3.96");
        assertEquals("POTENZIALE_NON_VALIDATO", byCategory.get("STAMPANTE|ORDINARIO_FUORI_MARGINE").get("effettoCredito"));
        assertEquals("POTENZIALE_NON_VALIDATO", byCategory.get("COMMERCIALISTA|ORDINARIO_FUORI_MARGINE").get("effettoCredito"));
        assertEquals("CREDITO_SOSPESO", byCategory.get("LAVAGGI_CARD|ORDINARIO_CONDIZIONATO_VOUCHER").get("effettoCredito"));
        assertEquals("CREDITO_SOSPESO", byCategory.get("PASTO|ECCEZIONE").get("effettoCredito"));
        assertGroup(byCategory,"LAVAGGI_CARD|ORDINARIO_CONDIZIONATO_VOUCHER",6,"48.69");
        assertGroup(byCategory,"CARBURANTE|ECCEZIONE",5,"112.75");
        assertGroup(byCategory,"PASTO|ECCEZIONE",1,"3.96");
        BigDecimal repairsTotal = byCategory.get("RICAMBI_RIPARAZIONI|COLLEGAMENTO_NON_PROVATO")
            .get("totaleDocumenti") instanceof BigDecimal v ? v : null;
        assertNull(repairsTotal);
        assertEquals(b("3466.56"),byCategory.get("RICAMBI_RIPARAZIONI|COLLEGAMENTO_NON_PROVATO").get("totaleRiepiloghi"));
        assertEquals(b("3615.01"),byCategory.values().stream()
            .filter(g -> "PRATICHE_TRASFERIMENTO".equals(g.get("categoria")))
            .map(g -> (BigDecimal)g.get("totaleRiepiloghi")).filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add));
        assertEquals(14,byCategory.values().stream()
            .filter(g -> "PRATICHE_TRASFERIMENTO".equals(g.get("categoria")))
            .mapToInt(g -> ((Number)g.get("documenti")).intValue()).sum());
        assertEquals(b("2914.80"),byCategory.values().stream()
            .filter(g -> "PRATICHE_TRASFERIMENTO".equals(g.get("categoria"))
                && Objects.toString(g.get("sottogruppo"),"").contains("NATURA_N1"))
            .map(g -> (BigDecimal)g.get("totaleRiepiloghi")).filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add));
        assertEquals(b("10.40"),byCategory.values().stream()
            .filter(g -> "PRATICHE_TRASFERIMENTO".equals(g.get("categoria"))
                && Objects.toString(g.get("sottogruppo"),"").contains("NATURA_N4"))
            .map(g -> (BigDecimal)g.get("totaleRiepiloghi")).filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add));
        assertEquals(b("124.39"),byCategory.values().stream()
            .filter(g -> "PRATICHE_TRASFERIMENTO".equals(g.get("categoria")))
            .map(g -> (BigDecimal)g.get("impostaXml")).reduce(BigDecimal.ZERO,BigDecimal::add));
        Map<?,?> n1 = byCategory.values().stream()
            .filter(g -> "PRATICHE_TRASFERIMENTO".equals(g.get("categoria"))
                && Objects.toString(g.get("sottogruppo"),"").contains("NATURA_N1")).findFirst().orElseThrow();
        Map<?,?> n4 = byCategory.values().stream()
            .filter(g -> "PRATICHE_TRASFERIMENTO".equals(g.get("categoria"))
                && Objects.toString(g.get("sottogruppo"),"").contains("NATURA_N4")).findFirst().orElseThrow();
        assertEquals("COSTO ACCESSORIO MARGINE LORDO (N1/N4 NEUTRI)", n1.get("effettoMargine"));
        assertEquals("FUORI COSTO MARGINE", n4.get("effettoMargine"));
        assertEquals(b("1327.41"),((Map<?,?>)preview.get("totali")).get("ivaXml"));
        assertEquals(b("412.50"),((Map<?,?>)preview.get("totali")).get("creditoPotenzialeNonValidato"));
        assertEquals(b("914.91"),((Map<?,?>)preview.get("totali")).get("creditoSospeso"));
        assertEquals(b("0.00"),((Map<?,?>)preview.get("totali")).get("creditoConfermato"));
    }

    @Test
    void conservaCategoriaEconomicaGeneraleConNaturaNeutraN1N4() {
        List<AnteprimaEconomicaDelegata.Riga> rows = new ArrayList<>();
        String[][] samples = {
            {"STAMPANTE", "Stampante e toner", "N1"},
            {"COMMERCIALISTA", "Commercialista tenuta contabilità", "N4"},
            {"LAVAGGI_CARD", "Card lavaggi auto", "N1"},
            {"PASTO", "Pasto ristorante", "N4"},
            {"CARBURANTE", "Rifornimento carburante", "N1"},
            {"MATERIALI_CONSUMO", "Additivo carburante AdBlue", "N4"},
            {"PUBBLICITA_SUBITO", "Pubblicità annunci Subito", "N1"}
        };
        long id = 1;
        for (String[] sample : samples) {
            String category = ClassificazioneEconomicaPreview.categoria(sample[2], sample[1]);
            rows.add(new AnteprimaEconomicaDelegata.Riga(id, category, sample[1], "ACQUISTO",
                sample[2], b("100.00"), BigDecimal.ZERO, null,
                false, false, false, false, false, false, false,
                "IT01234567890", "DOC-" + id + ":RIEPILOGO:0"));
            id++;
        }

        Map<String,Object> preview = AnteprimaEconomicaDelegata.genera(rows);
        List<Map<String,Object>> groups = (List<Map<String,Object>>) preview.get("gruppi");
        Map<String,Map<?,?>> byCategory = new HashMap<>();
        for (Map<String,Object> group : groups)
            byCategory.put(group.get("categoria") + "|" + group.get("sottogruppo"), group);

        for (String[] sample : samples) {
            String category = ClassificazioneEconomicaPreview.categoria(sample[2], sample[1]);
            Map<?,?> group = byCategory.get(category + "|NATURA_" + sample[2]);
            assertNotNull(group, "La categoria economica deve sopravvivere a Natura " + sample[2] + ": " + sample[1]);
            assertEquals("NEUTRO_NON_DETRAIBILE_DA_SOLO", group.get("trattamentoProposto"));
            assertEquals("NESSUN_CREDITO_IVA_PREVISTO", group.get("effettoCredito"));
        }
        assertFalse(byCategory.keySet().stream().anyMatch(key -> key.startsWith("NATURE_NEUTRE|")),
            "Le categorie generali riconosciute non devono collassare in NATURE_NEUTRE.");
    }

    private static void assertGroup(Map<String,Map<?,?>> groups,String key,int count,String tax) {
        assertEquals(count,groups.get(key).get("documenti"),key);
        assertEquals(b(tax),groups.get(key).get("impostaXml"),key);
    }
    private static String share(String total,int n,int index) {
        BigDecimal t=b(total), each=t.divide(b(String.valueOf(n)),2,java.math.RoundingMode.DOWN);
        return (index==n-1?t.subtract(each.multiply(b(String.valueOf(n-1)))):each).toPlainString();
    }
    private static AnteprimaEconomicaDelegata.Riga r(long id,String cat,String desc,String nature,
            String tax,String unused,String sub,String total) {
        BigDecimal vat = b(tax);
        BigDecimal gross = total == null ? null : b(total);
        BigDecimal taxable = gross == null ? null : gross.subtract(vat);
        return new AnteprimaEconomicaDelegata.Riga(id,cat,desc,"ACQUISTO",nature,taxable,vat,
            gross,false,false,false,false,false,false,false);
    }

    @Test
    void iconWashNonRestaNelGruppoNonDisambiguato() {
        List<AnteprimaEconomicaDelegata.Riga> rows = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            BigDecimal vat = i == 5 ? b("8.09") : b("8.12");
            rows.add(new AnteprimaEconomicaDelegata.Riga((long) i + 1,
                ClassificazioneEconomicaPreview.categoria(null, "ICON WASH ricarica servizi lavaggio"),
                "ICON WASH ricarica servizi lavaggio", "ACQUISTO", null,
                b("30.00"), vat, null, false, false, false, false, false, false, false,
                null, "ICON-WASH-" + i));
        }
        Map<String,Object> preview = AnteprimaEconomicaDelegata.genera(rows);
        List<Map<String,Object>> groups = (List<Map<String,Object>>) preview.get("gruppi");
        Map<?,?> wash = groups.stream()
            .filter(g -> "LAVAGGI_CARD".equals(g.get("categoria"))).findFirst().orElseThrow();
        assertEquals("ORDINARIO_CONDIZIONATO_VOUCHER", wash.get("sottogruppo"));
        assertEquals(6, wash.get("documenti"));
        assertEquals(b("48.69"), wash.get("impostaXml"));
        assertFalse(groups.stream().anyMatch(g -> "NON_DISAMBIGUATO".equals(g.get("sottogruppo"))));
        Map<?,?> primary = ((List<Map<?,?>>) preview.get("categoriePrimarie")).stream()
            .filter(g -> "ALTRI_SERVIZI_GENERALI".equals(g.get("categoria"))).findFirst().orElseThrow();
        assertEquals(6, primary.get("documentiDistinti"));
    }
}
