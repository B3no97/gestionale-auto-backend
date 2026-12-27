package com.example.gestionale_auto.iva.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Anteprima economica delegata, deterministica e read-only.
 * Non assegna trattamenti fiscali definitivi e non alimenta registri/liquidazioni.
 */
public final class AnteprimaEconomicaDelegata {
    private AnteprimaEconomicaDelegata() {}

    public record Riga(Long documentoId, String categoria, String descrizione, String direzione,
            String natura, BigDecimal imponibile, BigDecimal imposta, BigDecimal totaleDocumento,
            boolean veicoloUnivoco, boolean provenienzaVerificata, boolean mancataDetrazioneDocumentata,
            boolean collegamentoStockUnivoco, boolean costoSostenutoDaMc,
            boolean riaddebitatoComeAnticipazione, boolean voucherVerificato, String pivaFornitore, String chiaveRiepilogoIva) {
        public Riga(Long documentoId, String categoria, String descrizione, String direzione,
                String natura, BigDecimal imponibile, BigDecimal imposta, BigDecimal totaleDocumento,
                boolean veicoloUnivoco, boolean provenienzaVerificata, boolean mancataDetrazioneDocumentata,
                boolean collegamentoStockUnivoco, boolean costoSostenutoDaMc,
                boolean riaddebitatoComeAnticipazione, boolean voucherVerificato, String pivaFornitore) {
            this(documentoId, categoria, descrizione, direzione, natura, imponibile, imposta, totaleDocumento,
                veicoloUnivoco, provenienzaVerificata, mancataDetrazioneDocumentata, collegamentoStockUnivoco,
                costoSostenutoDaMc, riaddebitatoComeAnticipazione, voucherVerificato, pivaFornitore, null);
        }
        public Riga(Long documentoId, String categoria, String descrizione, String direzione,
                String natura, BigDecimal imponibile, BigDecimal imposta, BigDecimal totaleDocumento,
                boolean veicoloUnivoco, boolean provenienzaVerificata, boolean mancataDetrazioneDocumentata,
                boolean collegamentoStockUnivoco, boolean costoSostenutoDaMc,
                boolean riaddebitatoComeAnticipazione, boolean voucherVerificato) {
            this(documentoId, categoria, descrizione, direzione, natura, imponibile, imposta, totaleDocumento,
                veicoloUnivoco, provenienzaVerificata, mancataDetrazioneDocumentata, collegamentoStockUnivoco,
                costoSostenutoDaMc, riaddebitatoComeAnticipazione, voucherVerificato, null, null);
        }
    }

    private record Esito(String categoria, String sottogruppo, String trattamento, String detraibilita,
            String effetto, String motivazione, String eccezione) {}

    public static Map<String,Object> genera(List<Riga> righe) {
        Map<String,MutableGroup> grouped = new TreeMap<>();
        Map<String,MutablePrimaryCategory> primaryCategories = new TreeMap<>();
        Map<Long,Set<String>> categoriesByDocument = new HashMap<>();
        Map<Long,BigDecimal> documentTotals = new HashMap<>();
        Set<Long> documentsWithoutTotal = new HashSet<>();
        Map<String,Set<Long>> documentsByCategory = new TreeMap<>();
        Map<String,Map<String,Object>> campionePerCategoria = new TreeMap<>();
        Set<String> riepiloghiIvaUnivoci = new HashSet<>();
        List<Riga> ordered = new ArrayList<>(righe == null ? List.of() : righe);
        ordered.sort(Comparator.comparing((Riga r) -> Objects.toString(r.categoria(), ""))
            .thenComparing(r -> Objects.toString(r.descrizione(), "")));
        for (int rowIndex = 0; rowIndex < ordered.size(); rowIndex++) {
            Riga row = ordered.get(rowIndex);
            String summaryKey = row.chiaveRiepilogoIva() == null || row.chiaveRiepilogoIva().isBlank()
                ? "ROW:" + rowIndex : row.chiaveRiepilogoIva();
            String summaryIdentity = Objects.toString(row.documentoId(), "SENZA_DOCUMENTO") + "|" + summaryKey;
            riepiloghiIvaUnivoci.add(summaryIdentity);
            Esito e = valuta(row);
            primaryCategories.computeIfAbsent(e.categoria(), MutablePrimaryCategory::new).add(row, summaryIdentity);
            String key = String.join("|", e.categoria(), e.sottogruppo(), e.trattamento(), e.detraibilita());
            MutableGroup g = grouped.computeIfAbsent(key, k -> new MutableGroup(e));
            g.add(row, summaryIdentity);
            if (row.documentoId() != null && row.totaleDocumento() != null)
                documentTotals.put(row.documentoId(), row.totaleDocumento());
            if (row.documentoId() != null && row.totaleDocumento() == null)
                documentsWithoutTotal.add(row.documentoId());
            if (row.documentoId() != null) {
                categoriesByDocument.computeIfAbsent(row.documentoId(), k -> new TreeSet<>()).add(e.categoria());
                documentsByCategory.computeIfAbsent(e.categoria(), k -> new TreeSet<>()).add(row.documentoId());
            }
            if (!campionePerCategoria.containsKey(e.categoria())) {
                Map<String,Object> sample = new LinkedHashMap<>();
                sample.put("categoria", e.categoria());
                sample.put("sottogruppo", e.sottogruppo());
                sample.put("trattamentoProposto", e.trattamento());
                sample.put("effettoCredito", e.effetto());
                sample.put("effettoMargine", effettoMargine(e));
                sample.put("motivazione", e.motivazione());
                sample.put("verifiche", e.eccezione() == null ? List.of() : List.of(e.eccezione()));
                sample.put("soloCampione", true);
                campionePerCategoria.put(e.categoria(), sample);
            }
        }
        List<Map<String,Object>> campione = new ArrayList<>();
        List<String> samplePriority = List.of("VEICOLI_N5","RICAMBI_RIPARAZIONI","PRATICHE_TRASFERIMENTO",
            "PUBBLICITA_SUBITO","CARBURANTE","STAMPANTE","COMMERCIALISTA","LAVAGGI_CARD","PASTO");
        for (String category : samplePriority) {
            if (campione.size() < 5 && campionePerCategoria.containsKey(category))
                campione.add(campionePerCategoria.get(category));
        }
        for (Map.Entry<String,Map<String,Object>> entry : campionePerCategoria.entrySet()) {
            if (campione.size() >= 5) break;
            if (campione.stream().noneMatch(s -> entry.getKey().equals(s.get("categoria"))))
                campione.add(entry.getValue());
        }
        List<Map<String,Object>> groups = grouped.values().stream().map(MutableGroup::toMap).toList();
        List<Map<String,Object>> primaryCategoryTotals = primaryCategories.values().stream()
            .map(MutablePrimaryCategory::toMap).toList();
        List<Map<String,Object>> exceptions = new ArrayList<>();
        for (Map<String,Object> g : groups) {
            int n = ((Number) g.get("documenti")).intValue();
            String exception = Objects.toString(g.get("eccezione"), "");
            if (!exception.isBlank()) exceptions.add(Map.of("categoria",g.get("categoria"),
                "sottogruppo",g.get("sottogruppo"),"documenti",n,"motivo",exception));
        }
        long documentiPerCategoriaSomma = documentsByCategory.values().stream().mapToLong(Set::size).sum();
        long documentiConCategorieMultiple = categoriesByDocument.values().stream().filter(c -> c.size() > 1).count();
        boolean imponibileCompleto = groups.stream().allMatch(g -> g.get("imponibileXml") instanceof BigDecimal);
        boolean impostaCompleta = groups.stream().allMatch(g -> g.get("impostaXml") instanceof BigDecimal);
        boolean totaleDocumentiCompleto = documentTotals.keySet().containsAll(categoriesByDocument.keySet());
        BigDecimal imponibileTotale = imponibileCompleto ? sommaGruppi(groups, "imponibileXml") : null;
        BigDecimal impostaTotale = impostaCompleta ? sommaGruppi(groups, "impostaXml") : null;
        BigDecimal lordoRiepiloghi = imponibileCompleto && impostaCompleta
            ? sommaGruppi(groups, "totaleLordoXml") : null;
        BigDecimal lordoDocumenti = totaleDocumentiCompleto
            ? money(documentTotals.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)) : null;
        boolean quadraturaImportiCoerente = lordoRiepiloghi != null && lordoDocumenti != null
            && lordoRiepiloghi.compareTo(lordoDocumenti) == 0;
        boolean categorieDocumentoDisgiunte = documentiPerCategoriaSomma == categoriesByDocument.size();
        Map<String,Object> totals = new LinkedHashMap<>();
        totals.put("documenti", categoriesByDocument.size());
        totals.put("documentiDistinti", categoriesByDocument.size());
        totals.put("righeEconomiche", ordered.size());
        totals.put("riepiloghiIva", riepiloghiIvaUnivoci.size());
        totals.put("documentiConCategorieMultiple", documentiConCategorieMultiple);
        totals.put("documentiPerCategoria", documentsByCategory.entrySet().stream().collect(
            java.util.stream.Collectors.toMap(Map.Entry::getKey, e -> e.getValue().size(), (a,b) -> a, TreeMap::new)));
        totals.put("documentiPerCategoriaSomma", documentiPerCategoriaSomma);
        totals.put("categorieDocumentoDisgiunte", categorieDocumentoDisgiunte);
        totals.put("gruppi", groups.size());
        totals.put("totaleDocumentiUnivoci", lordoDocumenti);
        totals.put("documentiSenzaTotaleAttribuito", categoriesByDocument.size() - documentTotals.keySet().stream()
            .filter(categoriesByDocument::containsKey).count());
        totals.put("imponibileCompleto", imponibileCompleto);
        totals.put("impostaCompleta", impostaCompleta);
        totals.put("totaleDocumentiCompleto", totaleDocumentiCompleto);
        totals.put("imponibileEconomicoAttribuito", imponibileTotale);
        totals.put("impostaEconomicaAttribuita", impostaTotale);
        totals.put("totaleRiepiloghiAttribuito", lordoRiepiloghi);
        totals.put("totaleLordoEconomicoAttribuito", lordoRiepiloghi);
        totals.put("differenzaLordoDocumentiRiepiloghi", quadraturaImportiCoerente
            ? BigDecimal.ZERO.setScale(2) : (lordoRiepiloghi == null || lordoDocumenti == null ? null : money(lordoRiepiloghi.subtract(lordoDocumenti))));
        totals.put("quadraturaImportiCoerente", quadraturaImportiCoerente);
        totals.put("quadraturaEconomicaCoerente", quadraturaImportiCoerente && categorieDocumentoDisgiunte
            && imponibileCompleto && impostaCompleta && totaleDocumentiCompleto);
        totals.put("ivaXml", impostaTotale);
        totals.put("creditoPotenzialeNonValidato", sommaGruppiEffetto(groups, "POTENZIALE_NON_VALIDATO", impostaCompleta));
        totals.put("creditoSospeso", sommaGruppiEffetto(groups, "CREDITO_SOSPESO", impostaCompleta));
        totals.put("creditoConfermato", BigDecimal.ZERO.setScale(2));
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("versioneMotore", "Q3-DELEGATO-7");
        result.put("soloAnteprima", true);
        result.put("applicato", false);
        result.put("validazioneFiscaleEseguita", false);
        result.put("categoriePrimarie", primaryCategoryTotals);
        result.put("gruppi", groups);
        result.put("eccezioni", exceptions);
        result.put("campione5", campione);
        result.put("totali", totals);
        result.put("nota", "Proposte delegate Simone/Muse. Nessuna classificazione confermata, detrazione riconosciuta o scrittura fiscale eseguita.");
        return result;
    }

    private static BigDecimal sommaGruppi(List<Map<String,Object>> groups, String field) {
        return money(groups.stream().map(g -> (BigDecimal) g.get(field)).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static BigDecimal sommaGruppiEffetto(List<Map<String,Object>> groups, String effetto, boolean completa) {
        if (!completa) return null;
        return money(groups.stream().filter(g -> effetto.equals(g.get("effettoCredito")))
            .map(g -> (BigDecimal) g.get("impostaXml")).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static Esito valuta(Riga r) {
        String desc = norm(r.descrizione());
        String nature = norm(r.natura());
        String category = norm(r.categoria());
        if (category.contains("CONFLITTO_CLASSIFICAZIONE")) return exception("CLASSIFICAZIONE_DOCUMENTO_IN_CONFLITTO",
            "Pattern economici discordanti a livello documento: classificazione primaria sospesa e verifica manuale richiesta.");
        if (category.contains("VEICOLO_N5")) {
            boolean evidence = r.veicoloUnivoco() && r.provenienzaVerificata() && r.mancataDetrazioneDocumentata();
            return new Esito("VEICOLI_N5", "VEICOLO_MARGINE_GLOBALE",
                "MARGINE_GLOBALE_COSTO_LORDO_PROPOSTO", "NON_DETRAIBILE_PROPOSTO",
                "NESSUN_CREDITO_IVA_PREVISTO", "N5: costo lordo nel margine globale; prezzo di acquisto senza detrazione IVA.",
                evidence ? null : "Documentare identità veicolo, provenienza e mancata detrazione; non associare automaticamente al margine.");
        }
        if (category.contains("RIPAR") || has(desc,"RICAMB","RIPAR","OFFICINA","MANODOPERA","PNEUMATIC","CARROZZER","TAGLIANDO")) {
            if ("N1".equals(nature) || "N4".equals(nature))
                return new Esito("RICAMBI_RIPARAZIONI", "NATURA_"+nature,
                    "NEUTRO_NON_DETRAIBILE_DA_SOLO", "NEUTRA", "NESSUN_CREDITO_IVA_PREVISTO",
                    "Categoria economica ricambi/riparazioni mantenuta; Natura "+nature+" non sposta il documento né determina detraibilità.",
                    "Verificare il collegamento al veicolo e il trattamento fiscale senza riclassificare il documento.");
            boolean linked = r.collegamentoStockUnivoco();
            return new Esito("RICAMBI_RIPARAZIONI", linked ? "COLLEGAMENTO_STOCK_UNIVOCO" : "COLLEGAMENTO_NON_PROVATO",
                linked ? "MARGINE_GLOBALE_CONDIZIONATO" : "ECCEZIONE_DA_VERIFICARE",
                "NESSUNA_DETRAZIONE_AUTOMATICA", "CREDITO_SOSPESO",
                "Costo lordo; accessorio al margine solo con collegamento univoco a veicolo in stock destinato al margine.",
                linked ? null : "Collegamento univoco al veicolo di stock non documentato: eccezione, niente credito automatico.");
        }
        if (category.contains("TRASFER") || category.contains("PRATIC") || has(desc,"PASSAGGIO DI PROPRIETA","PASSAGGIO PROPRIETA","PRATICHE AUTO","PRATICA TRASFERIMENTO","AGENZIA PRATICHE","TRASFERIMENTO","DIRITTI PRA","MOTORIZZAZIONE")) {
            String transferRole = has(desc,"AGENZIA PRATICHE","DIRITTI AGENZIA","PRESTAZIONE AGENZIA") ? "AGENZIA_ORDINARIA"
                : has(desc,"ACQUISTO","VEICOLO IN INGRESSO","INTESTAZIONE M&C","INTESTATO M&C") ? "ACCESSORIO_ACQUISTO_MARGINE"
                : has(desc,"VENDITA","CLIENTE","VEICOLO IN USCITA") ? "PRATICA_VENDITA_CLIENTE" : "RUOLO_NON_DISAMBIGUATO";
            if ("N1".equals(nature) || "N4".equals(nature))
                return new Esito("PRATICHE_TRASFERIMENTO",transferRole+"|NATURA_"+nature,
                    "NEUTRO_NON_DETRAIBILE_DA_SOLO","NEUTRA","NESSUN_CREDITO_IVA_PREVISTO",
                    "Natura "+nature+" neutra: non genera credito IVA e non decide da sola la collocazione nel margine.",
                    "Verificare intestatario e ruolo della pratica; N1/N4 restano neutrali.");
            if (has(desc,"AGENZIA PRATICHE","DIRITTI AGENZIA","PRESTAZIONE AGENZIA")) {
                boolean borne = r.costoSostenutoDaMc() && !r.riaddebitatoComeAnticipazione();
                return new Esito("PRATICHE_TRASFERIMENTO","AGENZIA_ORDINARIA",
                    "ORDINARIO_POTENZIALMENTE_DETRAIBILE", "DA_VERIFICARE",
                    borne ? "POTENZIALE_NON_VALIDATO" : "CREDITO_SOSPESO",
                    "IVA agenzia ordinaria potenzialmente detraibile se costo sostenuto da M&C e non riaddebitato come anticipazione.",
                    borne ? "Verificare fattura, inerenza e prova che il costo non sia anticipazione riaddebitata." :
                        "Verificare intestazione M&C e assenza di riaddebito come anticipazione.");
            }
            if ("ACCESSORIO_ACQUISTO_MARGINE".equals(transferRole))
                return new Esito("PRATICHE_TRASFERIMENTO","ACCESSORIO_ACQUISTO_MARGINE",
                    "MARGINE_COSTO_LORDO_PROPOSTO","NON_DETRAIBILE_PROPOSTO","NESSUN_CREDITO_IVA_PREVISTO",
                    "Pratica intestata a M&C accessoria all'acquisto del veicolo in margine: costo lordo.",
                    "Verificare intestazione M&C e collegamento al veicolo in stock.");
            if ("PRATICA_VENDITA_CLIENTE".equals(transferRole))
                return new Esito("PRATICHE_TRASFERIMENTO","PRATICA_VENDITA_CLIENTE",
                    "FUORI_COSTO_MARGINE","NEUTRA_N1_N4_SE_PRESENTI","NESSUN_EFFETTO_SUL_COSTO_MARGINE",
                    "Pratica riferita alla vendita al cliente: esclusa dal costo del margine.",
                    "Verificare se si tratta di anticipazione in nome e per conto del cliente.");
            return new Esito("PRATICHE_TRASFERIMENTO","RUOLO_NON_DISAMBIGUATO",
                "ECCEZIONE_DA_VERIFICARE","NEUTRA_N1_N4_SE_PRESENTI","CREDITO_SOSPESO",
                "Pratica trasferimento non attribuita automaticamente a acquisto, vendita o prestazione agenzia.",
                "Identificare intestatario, fase acquisto/vendita e natura dell'eventuale prestazione agenzia.");
        }
        if ("N5".equals(nature)) {
            String retained = categoriaEconomicaRiconosciuta(category, desc);
            if (retained == null) retained = category;
            return new Esito(retained, "NATURA_N5", "NEUTRO_NON_DETRAIBILE_DA_SOLO",
                "NEUTRA", "NESSUN_CREDITO_IVA_PREVISTO",
                "Natura N5 rilevata su una componente del documento: mantenuta la categoria economica primaria del documento.",
                "Verificare il collegamento al veicolo e la coerenza complessiva del documento.");
        }
        if ("N1".equals(nature) || "N4".equals(nature)) {
            String recognizedCategory = categoriaEconomicaRiconosciuta(category, desc);
            if (recognizedCategory != null) {
                return new Esito(recognizedCategory, "NATURA_"+nature,
                    "NEUTRO_NON_DETRAIBILE_DA_SOLO", "NEUTRA", "NESSUN_CREDITO_IVA_PREVISTO",
                    "Categoria economica "+recognizedCategory+" mantenuta; Natura "+nature+" neutra: non determina da sola detraibilità o collocazione nel margine.",
                    "Verificare il documento e il trattamento applicabile: la categoria economica resta riconosciuta, ma non viene proposto alcun credito IVA.");
            }
            return new Esito("NATURE_NEUTRE","NATURA_"+nature,"NEUTRO_NON_DETRAIBILE_DA_SOLO",
                "NEUTRA","NESSUN_CREDITO_IVA_PREVISTO","N1/N4 non generano da soli IVA detraibile né decidono la collocazione nel margine.",null);
        }
        if (category.contains("PUBBLIC") || has(desc,"SUBITO","PUBBLICIT","INSERZION","ANNUNCIO"))
            return ordinary("PUBBLICITA_SUBITO","ORDINARIO_POTENZIALMENTE_DETRAIBILE",
                "Potenziale credito ordinario, fuori dal margine; subordinato a fattura e inerenza.");
        if (category.contains("STAMP") || has(desc,"STAMPANTE","TONER","CARTA STAMP"))
            return ordinary("STAMPANTE","ORDINARIO_POTENZIALMENTE_DETRAIBILE","Bene/consumo ordinario fuori dal margine; verificare intestazione e inerenza.");
        if (category.contains("COMMERCIAL") || has(desc,"COMMERCIALISTA","CONSULENZA CONTABILE","TENUTA CONTABIL"))
            return ordinary("COMMERCIALISTA","ORDINARIO_POTENZIALMENTE_DETRAIBILE","Servizio professionale ordinario fuori dal margine; verificare fattura e inerenza.");
        if (category.contains("LAVAG") || has(desc,"LAVAGG","AUTOLAVAGG","CARD LAVAGG","VOUCHER"))
            return new Esito("LAVAGGI_CARD","ORDINARIO_CONDIZIONATO_VOUCHER","ORDINARIO_DA_VERIFICARE",
                "DA_VERIFICARE","CREDITO_SOSPESO","Fuori margine; verificare voucher/card, intestazione e momento di effettuazione.",
                r.voucherVerificato() ? "Voucher verificato: controllare comunque documento fiscale e momento di effettuazione." :
                    "Verificare voucher/card, soggetto che acquista il servizio e momento di effettuazione.");
        if (category.contains("MATERIALI") || has(desc,"ADDITIVO","ADBLUE","UREA","LUBRIFICANTE","OLIO MOTORE","LIQUIDO REFRIGERANTE"))
            return exception("MATERIALI_CONSUMO","Materiale/consumabile distinto dal carburante: classificazione economica riconosciuta, trattamento fiscale da verificare.");
        if (category.contains("CARBUR") || has(desc,"CARBURANTE","BENZINA","GASOLIO","DIESEL","GPL","METANO"))
            return exception("CARBURANTE","Uso e inerenza da qualificare; nessuna detrazione integrale automatica.");
        if (category.contains("PAST") || has(desc,"PASTO","RISTORANTE","BAR","PRANZO","CENA"))
            return exception("PASTO","Verificare natura della spesa, inerenza e limiti applicabili; nessuna detrazione integrale automatica.");
        if (category.contains("SPESE_ACCESSORIE"))
            return exception("SPESE_ACCESSORIE","Spesa accessoria non ricondotta a una categoria specifica: verificare documento e inerenza.");
        if (category.contains("VEICOLO_NON_N5"))
            return exception("VEICOLO_NON_N5","Documento relativo a veicolo non N5: verificare natura e collegamento prima del trattamento fiscale.");
        return new Esito(category.contains("SERVIZI_GENERALI") || category.contains("ALTRI_SERVIZI")
                ? "ALTRI_SERVIZI_GENERALI" : "DA_CLASSIFICARE",
            "NON_DISAMBIGUATO","ECCEZIONE_DA_VERIFICARE","NON_DETERMINATA",
            "CREDITO_SOSPESO","Categoria economica generale riconosciuta senza attribuire un trattamento fiscale.",
            "Verificare natura del costo, intestazione e documentazione prima di ogni trattamento.");
    }

    private static String categoriaEconomicaRiconosciuta(String category, String description) {
        // Category recognition remains independent from the neutral VAT nature.
        // Additives/lubricants must win over generic fuel wording.
        if (category.contains("PRATIC") || category.contains("TRASFER")) return "PRATICHE_TRASFERIMENTO";
        if (category.contains("MATERIALI") || category.contains("RIPAR") || has(description,"ADDITIVO","ADBLUE","UREA","LUBRIFICANTE","OLIO MOTORE","LIQUIDO REFRIGERANTE","RICAMB","OFFICINA","PNEUMATIC","MANODOPERA"))
            return "RICAMBI_RIPARAZIONI";
        if (category.contains("PUBBLIC") || has(description,"SUBITO","PUBBLICIT","INSERZION","ANNUNCIO"))
            return "PUBBLICITA_SUBITO";
        if (category.contains("STAMP") || has(description,"STAMPANTE","TONER","CARTA STAMP","CARTUCCIA","CARTUCCE"))
            return "STAMPANTE";
        if (category.contains("COMMERCIAL") || has(description,"COMMERCIALISTA","CONSULENZA CONTABILE","TENUTA CONTABIL"))
            return "COMMERCIALISTA";
        if (category.contains("LAVAG") || has(description,"LAVAGG","AUTOLAVAGG","CARD LAVAGG","VOUCHER LAVAGG"))
            return "LAVAGGI_CARD";
        if (category.contains("CARBUR") || has(description,"CARBURANTE","BENZINA","GASOLIO","DIESEL","GPL","METANO"))
            return "CARBURANTE";
        if (category.contains("PAST") || has(description,"PASTO","RISTORANTE","BAR","PRANZO","CENA"))
            return "PASTO";
        if (category.contains("SPESE_ACCESSORIE")) return "SPESE_ACCESSORIE";
        if (category.contains("VEICOLO_NON_N5")) return "VEICOLO_NON_N5";
        if (category.contains("ALTRI_SERVIZI") || category.contains("SERVIZI_GENERALI"))
            return "ALTRI_SERVIZI_GENERALI";
        return null;
    }

    private static Esito ordinary(String category,String treatment,String reason) {
        return new Esito(category,"ORDINARIO_FUORI_MARGINE",treatment,"POTENZIALE_NON_VALIDATO",
            "POTENZIALE_NON_VALIDATO",reason,"Verificare intestazione, inerenza e requisiti di detrazione prima di riconoscere il credito.");
    }
    private static Esito exception(String category,String reason) {
        return new Esito(category,"ECCEZIONE", "ECCEZIONE_DA_VERIFICARE","NON_DETERMINATA",
            "CREDITO_SOSPESO",reason,reason);
    }
    private static boolean has(String text,String... terms) { for(String t:terms) if(text.contains(t)) return true; return false; }
    private static String norm(String s) { return s == null ? "" : s.toUpperCase(Locale.ROOT).replace('À','A').replace('È','E').replace('É','E').replace('Ì','I').replace('Ò','O').replace('Ù','U'); }
    private static BigDecimal money(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP); }

    private static String effettoMargine(Esito e) {
        if (e.sottogruppo().contains("ACCESSORIO_ACQUISTO_MARGINE"))
            return "COSTO ACCESSORIO MARGINE LORDO (N1/N4 NEUTRI)";
        if (e.sottogruppo().contains("PRATICA_VENDITA_CLIENTE"))
            return "FUORI COSTO MARGINE";
        if ("RICAMBI_RIPARAZIONI".equals(e.categoria()))
            return "MARGINE SOLO CON COLLEGAMENTO UNIVOCO A STOCK";
        if (e.trattamento().contains("MARGINE")) return "COSTO LORDO/CONDIZIONATO";
        return "FUORI MARGINE O SOSPESO";
    }

    /** Totali della categoria primaria documento: ogni riepilogo IVA entra una sola volta.
     * I sottogruppi restano una vista analitica separata e non definiscono la partizione.
     */
    private static final class MutablePrimaryCategory {
        final String categoria;
        final Set<Long> docs = new HashSet<>();
        final Set<String> riepiloghi = new HashSet<>();
        BigDecimal imponibile = BigDecimal.ZERO, imposta = BigDecimal.ZERO;
        boolean imponibileCompleto = true, impostaCompleta = true;
        MutablePrimaryCategory(String categoria) { this.categoria = categoria; }
        void add(Riga r, String riepilogoKey) {
            if (r.documentoId() != null) docs.add(r.documentoId());
            riepiloghi.add(riepilogoKey);
            if (r.imponibile() == null) imponibileCompleto = false; else imponibile = imponibile.add(r.imponibile());
            if (r.imposta() == null) impostaCompleta = false; else imposta = imposta.add(r.imposta());
        }
        Map<String,Object> toMap() {
            Map<String,Object> m = new LinkedHashMap<>();
            m.put("categoria", categoria);
            m.put("documentiDistinti", docs.size());
            m.put("riepiloghiIva", riepiloghi.size());
            m.put("imponibileXml", imponibileCompleto ? money(imponibile) : null);
            m.put("impostaXml", impostaCompleta ? money(imposta) : null);
            m.put("totaleLordoXml", imponibileCompleto && impostaCompleta ? money(imponibile.add(imposta)) : null);
            m.put("soloCategoriaPrimaria", true);
            return m;
        }
    }

    private static final class MutableGroup {
        final Esito e; final Set<Long> docs = new HashSet<>();
        final Set<String> fornitori = new TreeSet<>();
        final Set<String> descrizioni = new TreeSet<>();
        final Set<String> riepiloghi = new HashSet<>();
        BigDecimal imponibile=BigDecimal.ZERO, imposta=BigDecimal.ZERO, totaleRiepiloghi=BigDecimal.ZERO;
        boolean imponibileCompleto=true, impostaCompleta=true;
        int righeEconomiche=0;
        MutableGroup(Esito e){this.e=e;}
        void add(Riga r, String riepilogoKey) {
            righeEconomiche++;
            riepiloghi.add(riepilogoKey);
            if(r.documentoId()!=null) docs.add(r.documentoId());
            if(r.imponibile()!=null) imponibile=imponibile.add(r.imponibile()); else imponibileCompleto=false;
            if(r.imposta()!=null) imposta=imposta.add(r.imposta()); else impostaCompleta=false;
            if(r.imponibile()!=null && r.imposta()!=null) totaleRiepiloghi=totaleRiepiloghi.add(r.imponibile()).add(r.imposta());
            String piva = ClassificazioneEconomicaPreview.normalizzaPartitaIva(r.pivaFornitore());
            if (!piva.isBlank()) fornitori.add(piva);
            String descrizione = ClassificazioneEconomicaPreview.normalizzaDescrizione(r.descrizione());
            if (!descrizione.isBlank()) descrizioni.add(descrizione);
        }
        Map<String,Object> toMap(){
            Map<String,Object> m=new LinkedHashMap<>();
            m.put("categoria",e.categoria());m.put("sottogruppo",e.sottogruppo());
            m.put("trattamentoProposto",e.trattamento());m.put("detraibilitaProposta",e.detraibilita());
            m.put("documenti",docs.size());m.put("riepiloghiIva",riepiloghi.size());m.put("righeEconomiche",righeEconomiche);
            m.put("fornitoriPiva",List.copyOf(fornitori));
            m.put("descrizioniNormalizzate",List.copyOf(descrizioni));
            m.put("imponibileXml",imponibileCompleto ? money(imponibile) : null);m.put("impostaXml",impostaCompleta ? money(imposta) : null);
            m.put("totaleRiepiloghi",imponibileCompleto && impostaCompleta ? money(totaleRiepiloghi) : null);
            m.put("totaleLordoXml",imponibileCompleto && impostaCompleta ? money(totaleRiepiloghi) : null);
            // The invoice total is unique per document and is exposed only in the global totals.
            m.put("totaleDocumenti",null);m.put("effettoCredito",e.effetto());
            m.put("effettoMargine",effettoMargine(e));
            m.put("motivazione",e.motivazione());m.put("eccezione",e.eccezione());
            m.put("soloAnteprima",true);return m;
        }
    }
}
