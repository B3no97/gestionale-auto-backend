package com.example.gestionale_auto.amministrazione.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary;
import org.apache.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/**
 * Rappresentazione grafica di una FatturaPA.
 * I valori sono riportati esattamente come nell'XML (nessuna riformattazione di importi o date);
 * accanto ai codici viene aggiunta solo la loro descrizione ufficiale.
 * Ogni valore stampato in una sezione viene segnato come "usato": tutto ciò che resta finisce in
 * "Altre informazioni presenti nel documento", così nessun dato dell'XML viene perso.
 */
class FatturaPdfRenderer {

    static class TroppePagine extends RuntimeException {}

    private static final int MAX_PAGINE = 500;
    private static final float LARGHEZZA = PDRectangle.A4.getWidth();
    private static final float ALTEZZA = PDRectangle.A4.getHeight();
    private static final float MARGINE = 34;
    private static final float UTILE = LARGHEZZA - 2 * MARGINE;
    private static final float FONDO = 44;
    private static final Color ACCENTO = new Color(20, 66, 90);
    private static final Color GRIGIO = new Color(100, 106, 115);
    private static final Color LINEA = new Color(208, 213, 220);
    private static final Color SFONDO = new Color(238, 242, 246);

    private final PDDocument pdf = new PDDocument();
    private PDFont normale;
    private PDFont grassetto;
    private PDPageContentStream c;
    private float y;
    private final Set<Node> usati = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<String, Boolean> glifi = new HashMap<>();
    private final Map<String, PDComplexFileSpecification> allegati = new TreeMap<>();

    static byte[] genera(Element radice) throws IOException {
        return new FatturaPdfRenderer().render(radice);
    }

    private byte[] render(Element radice) throws IOException {
        try (pdf; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            normale = font("DejaVuSans.ttf");
            grassetto = font("DejaVuSans-Bold.ttf");

            Element header = figlio(radice, "FatturaElettronicaHeader");
            List<Element> body = figli(radice, "FatturaElettronicaBody");
            String piede = "";
            List<String> riferimentiPiede = new ArrayList<>();
            int totale = Math.max(1, body.size());
            for (int i = 0; i < totale; i++) {
                Element b = i < body.size() ? body.get(i) : null;
                nuovaPagina();
                Element generali = percorso(b, "DatiGenerali", "DatiGeneraliDocumento");
                intestazione(generali, totale > 1 ? "Documento " + (i + 1) + " di " + totale + " (lotto)" : null);
                soggetti(header);
                if (i == 0) trasmissione(radice, header);
                if (b != null) corpo(b);
                int fine = pdf.getNumberOfPages();
                String numero = testoDi(figlio(generali, "Numero"));
                String data = testoDi(figlio(generali, "Data"));
                piede = (numero.isEmpty() ? "" : " · N. " + numero) + (data.isEmpty() ? "" : " del " + data);
                while (riferimentiPiede.size() < fine) riferimentiPiede.add(piede);
            }
            altreInformazioni(radice);
            while (riferimentiPiede.size() < pdf.getNumberOfPages()) riferimentiPiede.add(piede);
            c.close();
            numeraPagine(riferimentiPiede);
            incorporaAllegati();

            pdf.getDocumentInformation().setTitle("Copia di consultazione XML FatturaPA");
            pdf.getDocumentInformation().setSubject("Rappresentazione grafica dei dati della fattura elettronica originale");
            pdf.save(output);
            return output.toByteArray();
        }
    }

    // ---------------------------------------------------------------- sezioni

    private void intestazione(Element generali, String lotto) throws IOException {
        String tipo = prendi(generali, "TipoDocumento");
        String numero = prendi(generali, "Numero");
        String data = prendi(generali, "Data");
        String divisa = prendi(generali, "Divisa");
        String totale = prendi(generali, "ImportoTotaleDocumento");

        rettangolo(MARGINE, y - 58, UTILE, 58, ACCENTO);
        String titolo = tipo == null ? "FATTURA ELETTRONICA" : decodifica("TipoDocumento", tipo);
        float corpoTitolo = 15;
        while (corpoTitolo > 9 && larghezza(titolo, grassetto, corpoTitolo) > UTILE * 0.62f) corpoTitolo -= 0.5f;
        scrivi(titolo, MARGINE + 12, y - 22, grassetto, corpoTitolo, Color.WHITE);
        scrivi("Numero " + oNd(numero) + "   ·   Data " + oNd(data), MARGINE + 12, y - 40, normale, 10, Color.WHITE);
        if (lotto != null) scrivi(lotto, MARGINE + 12, y - 52, normale, 7, Color.WHITE);
        if (totale != null) {
            String importo = totale + (divisa == null ? "" : " " + divisa);
            float destra = MARGINE + UTILE - 12;
            scrivi("TOTALE DOCUMENTO", destra - larghezza("TOTALE DOCUMENTO", normale, 7), y - 18, normale, 7, Color.WHITE);
            scrivi(importo, destra - larghezza(importo, grassetto, 17), y - 40, grassetto, 17, Color.WHITE);
        }
        y -= 66;

        List<String[]> dati = new ArrayList<>();
        aggiungi(dati, "Tipo documento", tipo == null ? null : tipo);
        aggiungi(dati, "Numero", numero);
        aggiungi(dati, "Data", data);
        aggiungi(dati, "Valuta", divisa);
        aggiungi(dati, "Importo totale documento", totale);
        griglia(dati, 5);
        for (Element causale : figli(generali, "Causale")) {
            paragrafo("Causale", prendi(causale));
        }
    }

    private void soggetti(Element header) throws IOException {
        Element cedente = figlio(header, "CedentePrestatore");
        Element cessionario = figlio(header, "CessionarioCommittente");
        // gli stessi soggetti si ripetono per ogni documento di un lotto
        List<String[]> a = nomePrima(voci(cedente, true));
        List<String[]> b = nomePrima(voci(cessionario, true));
        float meta = (UTILE - 10) / 2;
        List<Riga> sinistra = righeRiquadro(a, meta - 16);
        List<Riga> destra = righeRiquadro(b, meta - 16);
        float altezza = 24 + Math.max(altezza(sinistra), altezza(destra));
        if (altezza > ALTEZZA - 2 * MARGINE - FONDO) {
            blocco("Cedente / Prestatore", a);
            blocco("Cessionario / Committente", b);
            return;
        }
        y -= 4;
        assicura(altezza);
        riquadro(MARGINE, meta, altezza, "CEDENTE / PRESTATORE", sinistra);
        riquadro(MARGINE + meta + 10, meta, altezza, "CESSIONARIO / COMMITTENTE", destra);
        y -= altezza + 6;
    }

    private static boolean isNome(String etichetta) {
        return etichetta.equals("Denominazione") || etichetta.equals("Nome") || etichetta.equals("Cognome");
    }

    private static List<String[]> nomePrima(List<String[]> voci) {
        voci.sort(Comparator.comparing(v -> !isNome(v[0])));
        return voci;
    }

    private void trasmissione(Element radice, Element header) throws IOException {
        List<String[]> dati = new ArrayList<>();
        NamedNodeMap attributi = radice.getAttributes();
        for (int i = 0; i < attributi.getLength(); i++) {
            Node a = attributi.item(i);
            if ("versione".equals(a.getNodeName())) {
                dati.add(new String[]{"Versione del formato", a.getNodeValue()});
                usati.add(a);
            }
        }
        dati.addAll(voci(figlio(header, "DatiTrasmissione"), false));
        blocco("Dati di trasmissione", dati);
        for (Element altro : figli(header)) {
            if (!altro.getLocalName().equals("DatiTrasmissione") && !altro.getLocalName().startsWith("Cedente")
                    && !altro.getLocalName().startsWith("Cessionario")) {
                List<String[]> campi = voci(altro, false);
                if (figli(altro).isEmpty()) {
                    String valore = prendi(altro);
                    if (valore != null) campi.add(new String[]{etichetta(altro.getLocalName()), decodifica(altro.getLocalName(), valore)});
                }
                blocco(etichetta(altro.getLocalName()), campi);
            }
        }
    }

    private void corpo(Element body) throws IOException {
        Element generali = figlio(body, "DatiGenerali");
        Element documento = figlio(generali, "DatiGeneraliDocumento");

        tabellaGruppi("Ritenute", figli(documento, "DatiRitenuta"));
        blocco("Bollo", voci(figlio(documento, "DatiBollo"), false));
        tabellaGruppi("Cassa previdenziale", figli(documento, "DatiCassaPrevidenziale"));
        tabellaGruppi("Sconti / maggiorazioni sul documento", figli(documento, "ScontoMaggiorazione"));
        blocco("Altri dati del documento", voci(documento, false));

        for (String nome : List.of("DatiOrdineAcquisto", "DatiContratto", "DatiConvenzione", "DatiRicezione",
                "DatiFattureCollegate", "DatiSAL", "DatiDDT", "DatiTrasporto", "FatturaPrincipale")) {
            tabellaGruppi(etichetta(nome), figli(generali, nome));
        }

        Element beni = figlio(body, "DatiBeniServizi");
        righeDettaglio(figli(beni, "DettaglioLinee"));
        tabellaGruppi("Riepilogo IVA", figli(beni, "DatiRiepilogo"));
        tabellaGruppi("Dati veicoli", figli(body, "DatiVeicoli"));
        for (Element pagamento : figli(body, "DatiPagamento")) {
            sezione("Pagamento");
            String condizioni = prendi(figlio(pagamento, "CondizioniPagamento"));
            if (condizioni != null) paragrafo("Condizioni di pagamento", decodifica("CondizioniPagamento", condizioni));
            gruppi(figli(pagamento, "DettaglioPagamento"));
        }
        allegati(figli(body, "Allegati"));
    }

    private void righeDettaglio(List<Element> linee) throws IOException {
        if (linee.isEmpty()) return;
        sezione("Dettaglio righe (" + linee.size() + ")");
        String[] titoli = {"N.", "Descrizione", "Quantità", "U.M.", "Prezzo unit.", "Sconto / Magg.", "Prezzo totale", "IVA %", "Natura"};
        float[] pesi = {26, 158, 46, 30, 74, 56, 62, 34, 33};
        boolean[] destra = {false, false, true, false, true, true, true, true, false};
        Tabella t = new Tabella(titoli, pesi, destra);
        for (Element l : linee) {
            String numero = prendi(l, "NumeroLinea");
            String descrizione = prendi(l, "Descrizione");
            String quantita = prendi(l, "Quantita");
            String um = prendi(l, "UnitaMisura");
            String prezzo = prendi(l, "PrezzoUnitario");
            String totale = prendi(l, "PrezzoTotale");
            String iva = prendi(l, "AliquotaIVA");
            String natura = prendi(l, "Natura");
            List<String> sconti = new ArrayList<>();
            for (Element s : figli(l, "ScontoMaggiorazione")) {
                String tipo = prendi(s, "Tipo");
                String percentuale = prendi(s, "Percentuale");
                String importo = prendi(s, "Importo");
                StringBuilder v = new StringBuilder(tipo == null ? "" : decodifica("Tipo", tipo));
                if (percentuale != null) v.append(' ').append(percentuale).append('%');
                if (importo != null) v.append(' ').append(importo);
                sconti.add(v.toString().trim());
            }
            StringBuilder dettagli = new StringBuilder();
            for (String[] v : voci(l, false)) dettagli.append('\n').append(v[0]).append(": ").append(v[1]);
            t.riga(new String[]{numero, descrizione, quantita, um, prezzo, String.join("\n", sconti), totale, iva, natura},
                    dettagli.toString().strip());
        }
        y -= 4;
    }

    private void allegati(List<Element> elenco) throws IOException {
        if (elenco.isEmpty()) return;
        sezione("Allegati");
        int n = 0;
        for (Element a : elenco) {
            n++;
            String nome = testoDi(figlio(a, "NomeAttachment"));
            List<String[]> dati = new ArrayList<>();
            Element contenuto = figlio(a, "Attachment");
            if (contenuto != null) {
                try {
                    byte[] bytes = Base64.getMimeDecoder().decode(testoDi(contenuto));
                    String file = nome.isEmpty() ? "allegato-" + n : nome;
                    if (allegati.containsKey(file)) file = n + "-" + pdf.getNumberOfPages() + "-" + file;
                    allegati.put(file, specifica(file, bytes));
                    usati.add(contenuto);
                    dati.add(new String[]{"Contenuto", "file di " + bytes.length + " byte incluso in questo PDF (pannello allegati): " + file});
                } catch (IllegalArgumentException e) {
                    // base64 non valido: il testo originale resta tra i dati e viene stampato
                }
            }
            dati.addAll(0, voci(a, false));
            griglia(dati, 2);
            separatore();
        }
    }

    private void altreInformazioni(Element radice) throws IOException {
        for (Element e : figli(radice)) {
            if ("Signature".equals(e.getLocalName())) {
                segnaTutto(e);
                sezione("Firma digitale");
                paragrafo("Nota", "Il file contiene una firma digitale XML. La sua validità non viene verificata da questo PDF.");
            }
        }
        List<String[]> resto = new ArrayList<>();
        raccogli(radice, "", resto, true);
        if (!resto.isEmpty()) blocco("Altre informazioni presenti nel documento", resto);
    }

    // ---------------------------------------------------------------- lettura XML

    private static List<Element> figli(Element e) {
        List<Element> r = new ArrayList<>();
        if (e == null) return r;
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element x) r.add(x);
        }
        return r;
    }

    private static List<Element> figli(Element e, String nome) {
        return figli(e).stream().filter(x -> nome.equals(x.getLocalName())).toList();
    }

    private static Element figlio(Element e, String nome) {
        List<Element> r = figli(e, nome);
        return r.isEmpty() ? null : r.get(0);
    }

    private static Element percorso(Element e, String... nomi) {
        for (String n : nomi) e = figlio(e, n);
        return e;
    }

    private static String testoDi(Element e) {
        return e == null ? "" : e.getTextContent().strip();
    }

    /** Valore di un elemento semplice, segnato come stampato. */
    private String prendi(Element e) {
        if (e == null || !figli(e).isEmpty() || usati.contains(e)) return null;
        usati.add(e);
        return testoDi(e).isEmpty() ? "(vuoto)" : testoDi(e);
    }

    private String prendi(Element padre, String nome) {
        return prendi(figlio(padre, nome));
    }

    private void segnaTutto(Element e) {
        usati.add(e);
        figli(e).forEach(this::segnaTutto);
    }

    /** Tutti i valori non ancora stampati sotto l'elemento, come coppie etichetta/valore. */
    private List<String[]> voci(Element e, boolean soggetto) {
        List<String[]> r = new ArrayList<>();
        if (e == null) return r;
        // i soggetti vengono ristampati per ogni documento di un lotto
        if (soggetto) rimuoviUsati(e);
        raccogli(e, "", r, false);
        return r;
    }

    private void rimuoviUsati(Element e) {
        usati.remove(e);
        figli(e).forEach(this::rimuoviUsati);
    }

    private void raccogli(Element e, String prefisso, List<String[]> out, boolean percorsoCompleto) {
        NamedNodeMap attributi = e.getAttributes();
        for (int i = 0; i < attributi.getLength(); i++) {
            Node a = attributi.item(i);
            String uri = a.getNamespaceURI();
            boolean tecnico = uri != null && (uri.equals("http://www.w3.org/2000/xmlns/")
                    || uri.equals("http://www.w3.org/2001/XMLSchema-instance"));
            if (!tecnico && !usati.contains(a)) {
                out.add(new String[]{unisci(prefisso, etichetta(a.getLocalName() == null ? a.getNodeName() : a.getLocalName())), a.getNodeValue()});
                usati.add(a);
            }
        }
        List<Element> figli = figli(e);
        if (!figli.isEmpty()) {
            // testo libero accanto a sotto-elementi (non previsto dal tracciato, ma non va perso)
            for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
                if (n.getNodeType() == Node.TEXT_NODE && !n.getNodeValue().isBlank() && !usati.contains(n)) {
                    out.add(new String[]{prefisso.isEmpty() ? etichetta(e.getLocalName()) : prefisso, n.getNodeValue().strip()});
                    usati.add(n);
                }
            }
        }
        Map<String, Integer> totali = new HashMap<>();
        figli.forEach(f -> totali.merge(f.getLocalName(), 1, Integer::sum));
        Map<String, Integer> visti = new HashMap<>();
        for (Element f : figli) {
            String nome = f.getLocalName();
            int indice = visti.merge(nome, 1, Integer::sum);
            String et = etichetta(nome) + (totali.get(nome) > 1 ? " " + indice : "");
            if (figli(f).isEmpty()) {
                NamedNodeMap attr = f.getAttributes();
                String valore = prendi(f);
                if (valore != null) out.add(new String[]{unisci(prefisso, et), decodifica(nome, valore)});
                if (attr.getLength() > 0) raccogli(f, unisci(prefisso, et), out, percorsoCompleto);
            } else {
                // nei blocchi normali si omettono i contenitori poco informativi
                boolean trasparente = !percorsoCompleto && totali.get(nome) == 1 && !DA_SPECIFICARE.contains(nome);
                raccogli(f, trasparente ? prefisso : unisci(prefisso, et), out, percorsoCompleto);
            }
        }
    }

    /** Blocchi i cui campi, senza il nome del blocco, sarebbero ambigui. */
    private static final Set<String> DA_SPECIFICARE = Set.of("IdTrasmittente", "ContattiTrasmittente",
            "DatiAnagraficiVettore", "IndirizzoResa", "StabileOrganizzazione", "RappresentanteFiscale", "IscrizioneREA");

    private static String unisci(String a, String b) {
        return a.isEmpty() ? b : a + " › " + b;
    }

    private static void aggiungi(List<String[]> dati, String etichetta, String valore) {
        if (valore != null) dati.add(new String[]{etichetta, etichetta.equals("Tipo documento") ? decodifica("TipoDocumento", valore) : valore});
    }

    private static String oNd(String v) {
        return v == null ? "—" : v;
    }

    // ---------------------------------------------------------------- composizione

    private record Riga(String testo, boolean forte, float corpo, Color colore) {
        float altezza() { return corpo + 3.2f; }
    }

    private static float altezza(List<Riga> righe) {
        float h = 0;
        for (Riga r : righe) h += r.altezza();
        return h;
    }

    private List<Riga> righeRiquadro(List<String[]> voci, float larghezza) throws IOException {
        List<Riga> r = new ArrayList<>();
        for (String[] v : voci) {
            boolean nome = isNome(v[0]);
            for (String s : aCapo(v[0] + ": " + v[1], nome ? grassetto : normale, nome ? 9.5f : 8, larghezza)) {
                r.add(new Riga(s, nome, nome ? 9.5f : 8, Color.BLACK));
            }
        }
        if (r.isEmpty()) r.add(new Riga("Nessun dato presente", false, 8, GRIGIO));
        return r;
    }

    private void riquadro(float x, float w, float h, String titolo, List<Riga> righe) throws IOException {
        rettangolo(x, y - 17, w, 17, SFONDO);
        cornice(x, y - h, w, h);
        scrivi(titolo, x + 8, y - 12, grassetto, 8, ACCENTO);
        float riga = y - 19;
        for (Riga r : righe) {
            riga -= r.altezza();
            scrivi(r.testo(), x + 8, riga + 2, r.forte() ? grassetto : normale, r.corpo(), r.colore());
        }
    }

    private void sezione(String titolo) throws IOException {
        y -= 8;
        assicura(60);
        rettangolo(MARGINE, y - 17, 3, 15, ACCENTO);
        scrivi(titolo.toUpperCase(Locale.ITALY), MARGINE + 9, y - 13, grassetto, 10, ACCENTO);
        linea(MARGINE, y - 19, MARGINE + UTILE, y - 19);
        y -= 25;
    }

    private void blocco(String titolo, List<String[]> dati) throws IOException {
        if (dati.isEmpty()) return;
        sezione(titolo);
        griglia(dati, 3);
    }

    /** Etichetta piccola sopra e valore sotto, su più colonne; i testi lunghi occupano tutta la riga. */
    private void griglia(List<String[]> dati, int colonne) throws IOException {
        float passo = UTILE / colonne;
        List<String[]> riga = new ArrayList<>();
        for (String[] v : dati) {
            boolean lungo = larghezza(v[1], normale, 9) > passo - 10 && v[1].length() > 40;
            if (lungo) {
                rigaGriglia(riga, passo);
                paragrafo(v[0], v[1]);
                continue;
            }
            riga.add(v);
            if (riga.size() == colonne) rigaGriglia(riga, passo);
        }
        rigaGriglia(riga, passo);
    }

    private void rigaGriglia(List<String[]> riga, float passo) throws IOException {
        if (riga.isEmpty()) return;
        List<List<String>> etichette = new ArrayList<>();
        List<List<String>> valori = new ArrayList<>();
        float h = 0;
        for (String[] v : riga) {
            List<String> e = aCapo(v[0], normale, 6.8f, passo - 10);
            List<String> t = aCapo(v[1], normale, 9, passo - 10);
            etichette.add(e);
            valori.add(t);
            h = Math.max(h, e.size() * 9 + t.size() * 11.5f);
        }
        assicura(h + 5);
        for (int i = 0; i < riga.size(); i++) {
            float riga1 = y;
            for (String s : etichette.get(i)) { riga1 -= 9; scrivi(s, MARGINE + i * passo, riga1 + 2, normale, 6.8f, GRIGIO); }
            for (String s : valori.get(i)) { riga1 -= 11.5f; scrivi(s, MARGINE + i * passo, riga1 + 2.5f, normale, 9, Color.BLACK); }
        }
        y -= h + 5;
        riga.clear();
    }

    /** Testo a tutta larghezza, che può proseguire sulle pagine successive. */
    private void paragrafo(String etichetta, String testo) throws IOException {
        if (testo == null) return;
        assicura(22);
        y -= 9;
        scrivi(etichetta, MARGINE, y + 2, normale, 6.8f, GRIGIO);
        for (String s : aCapo(testo, normale, 9, UTILE)) {
            assicura(12);
            y -= 11.5f;
            scrivi(s, MARGINE, y + 2.5f, normale, 9, Color.BLACK);
        }
        y -= 5;
    }

    private void separatore() throws IOException {
        linea(MARGINE, y, MARGINE + UTILE, y);
        y -= 5;
    }

    /** Elementi ripetuti dello stesso tipo: tabella se le colonne sono poche, altrimenti schede. */
    private void tabellaGruppi(String titolo, List<Element> elementi) throws IOException {
        if (elementi.isEmpty()) return;
        sezione(titolo);
        gruppi(elementi);
    }

    private void gruppi(List<Element> elementi) throws IOException {
        List<List<String[]>> schede = new ArrayList<>();
        LinkedHashSet<String> colonne = new LinkedHashSet<>();
        for (Element e : elementi) {
            List<String[]> v = figli(e).isEmpty() ? new ArrayList<>() : voci(e, false);
            if (figli(e).isEmpty()) {
                String valore = prendi(e);
                if (valore != null) v.add(new String[]{etichetta(e.getLocalName()), valore});
            }
            if (!v.isEmpty()) {
                schede.add(v);
                v.forEach(x -> colonne.add(x[0]));
            }
        }
        if (colonne.size() > 1 && colonne.size() <= 6) {
            float[] pesi = new float[colonne.size()];
            Arrays.fill(pesi, 1);
            Tabella t = new Tabella(colonne.toArray(String[]::new), pesi, new boolean[colonne.size()]);
            for (List<String[]> s : schede) {
                Map<String, String> m = new HashMap<>();
                s.forEach(x -> m.put(x[0], x[1]));
                t.riga(colonne.stream().map(m::get).toArray(String[]::new), "");
            }
            y -= 4;
        } else {
            for (int i = 0; i < schede.size(); i++) {
                griglia(schede.get(i), 3);
                if (i < schede.size() - 1) separatore();
            }
        }
    }

    private class Tabella {
        private final String[] titoli;
        private final float[] larghezze;
        private final boolean[] destra;
        private boolean pari;

        Tabella(String[] titoli, float[] pesi, boolean[] destra) throws IOException {
            this.titoli = titoli;
            this.destra = destra;
            float somma = 0;
            for (float p : pesi) somma += p;
            larghezze = new float[pesi.length];
            for (int i = 0; i < pesi.length; i++) larghezze[i] = pesi[i] * UTILE / somma;
            assicura(50);
            testata();
        }

        private void testata() throws IOException {
            List<List<String>> celle = new ArrayList<>();
            int max = 1;
            for (int i = 0; i < titoli.length; i++) {
                celle.add(aCapo(titoli[i], grassetto, 7, larghezze[i] - 6));
                max = Math.max(max, celle.get(i).size());
            }
            float h = max * 9 + 6;
            rettangolo(MARGINE, y - h, UTILE, h, SFONDO);
            float x = MARGINE;
            for (int i = 0; i < titoli.length; i++) {
                for (int r = 0; r < celle.get(i).size(); r++) {
                    cella(celle.get(i).get(r), x, i, y - 11 - r * 9, grassetto, 7, ACCENTO);
                }
                x += larghezze[i];
            }
            y -= h;
        }

        private void cella(String s, float x, int i, float base, PDFont f, float corpo, Color colore) throws IOException {
            float px = destra[i] ? x + larghezze[i] - 3 - larghezza(s, f, corpo) : x + 3;
            scrivi(s, px, base, f, corpo, colore);
        }

        /** La nota (dati aggiuntivi della riga) va sotto la seconda colonna, su più colonne. */
        void riga(String[] valori, String nota) throws IOException {
            List<List<String>> celle = new ArrayList<>();
            int max = 1;
            for (int i = 0; i < valori.length; i++) {
                String v = valori[i] == null ? "" : valori[i];
                celle.add(v.isEmpty() ? List.of() : aCapo(v, normale, 8, larghezze[i] - 6));
                max = Math.max(max, celle.get(i).size());
            }
            float larghezzaNota = larghezze.length > 1 ? UTILE - larghezze[0] - 8 : UTILE;
            List<String> note = nota.isEmpty() ? List.of() : aCapo(nota, normale, 7, larghezzaNota);
            float h = max * 10.5f + note.size() * 9.5f + 5;
            if (y - h < FONDO && h < ALTEZZA - 2 * MARGINE - FONDO - 30) {
                nuovaPagina();
                testata();
            }
            int r = 0;
            int n = 0;
            // una riga più alta di una pagina prosegue sulla successiva
            while (r < max || n < note.size()) {
                if (y - 14 < FONDO) {
                    nuovaPagina();
                    testata();
                }
                if (r < max) {
                    float x = MARGINE;
                    for (int i = 0; i < valori.length; i++) {
                        if (r < celle.get(i).size()) cella(celle.get(i).get(r), x, i, y - 10, normale, 8, Color.BLACK);
                        x += larghezze[i];
                    }
                    y -= 10.5f;
                    r++;
                } else {
                    scrivi(note.get(n++), MARGINE + (larghezze.length > 1 ? larghezze[0] : 0) + 3, y - 9, normale, 7, GRIGIO);
                    y -= 9.5f;
                }
            }
            y -= 5;
            linea(MARGINE, y, MARGINE + UTILE, y);
        }
    }

    // ---------------------------------------------------------------- disegno

    private PDFont font(String nome) throws IOException {
        try (InputStream in = FatturaPdfRenderer.class.getResourceAsStream("/fonts/" + nome)) {
            if (in == null) throw new IOException("Font non trovato: " + nome);
            return PDType0Font.load(pdf, in);
        }
    }

    private void nuovaPagina() throws IOException {
        if (c != null) c.close();
        if (pdf.getNumberOfPages() >= MAX_PAGINE) throw new TroppePagine();
        PDPage pagina = new PDPage(PDRectangle.A4);
        pdf.addPage(pagina);
        c = new PDPageContentStream(pdf, pagina);
        y = ALTEZZA - MARGINE;
    }

    private void assicura(float h) throws IOException {
        if (y - h < FONDO) nuovaPagina();
    }

    /** Sostituisce i caratteri che il font non possiede con il loro codice, senza farli sparire. */
    private String stampabile(String s, PDFont f) {
        StringBuilder r = new StringBuilder();
        s.codePoints().forEach(cp -> {
            if (Character.isISOControl(cp)) {
                r.append(' ');
                return;
            }
            String ch = new String(Character.toChars(cp));
            boolean ok = glifi.computeIfAbsent(f.getName() + cp, k -> {
                try {
                    f.encode(ch);
                    return true;
                } catch (IOException | IllegalArgumentException e) {
                    return false;
                }
            });
            r.append(ok ? ch : String.format("[U+%04X]", cp));
        });
        return r.toString();
    }

    private float larghezza(String s, PDFont f, float corpo) throws IOException {
        return f.getStringWidth(stampabile(s, f)) / 1000 * corpo;
    }

    private List<String> aCapo(String testo, PDFont f, float corpo, float max) throws IOException {
        List<String> righe = new ArrayList<>();
        for (String paragrafo : testo.split("\\R", -1)) {
            StringBuilder riga = new StringBuilder();
            float larga = 0;
            for (String parola : paragrafo.replace('\t', ' ').split("(?<= )")) {
                float w = larghezza(parola, f, corpo);
                if (larga + w <= max) {
                    riga.append(parola);
                    larga += w;
                    continue;
                }
                if (!riga.isEmpty()) {
                    righe.add(riga.toString());
                    riga.setLength(0);
                    larga = 0;
                }
                if (w <= max) {
                    riga.append(parola);
                    larga = w;
                    continue;
                }
                // parola più larga della colonna (codici, IBAN): va spezzata
                for (int cp : parola.codePoints().toArray()) {
                    String ch = new String(Character.toChars(cp));
                    float wc = larghezza(ch, f, corpo);
                    if (larga + wc > max && !riga.isEmpty()) {
                        righe.add(riga.toString());
                        riga.setLength(0);
                        larga = 0;
                    }
                    riga.append(ch);
                    larga += wc;
                }
            }
            righe.add(riga.toString());
        }
        return righe;
    }

    private void scrivi(String s, float x, float base, PDFont f, float corpo, Color colore) throws IOException {
        c.beginText();
        c.setFont(f, corpo);
        c.setNonStrokingColor(colore);
        c.newLineAtOffset(x, base);
        c.showText(stampabile(s, f));
        c.endText();
    }

    private void rettangolo(float x, float yy, float w, float h, Color colore) throws IOException {
        c.setNonStrokingColor(colore);
        c.addRect(x, yy, w, h);
        c.fill();
    }

    private void cornice(float x, float yy, float w, float h) throws IOException {
        c.setStrokingColor(LINEA);
        c.setLineWidth(0.7f);
        c.addRect(x, yy, w, h);
        c.stroke();
    }

    private void linea(float x1, float y1, float x2, float y2) throws IOException {
        c.setStrokingColor(LINEA);
        c.setLineWidth(0.5f);
        c.moveTo(x1, y1);
        c.lineTo(x2, y2);
        c.stroke();
    }

    private void numeraPagine(List<String> riferimenti) throws IOException {
        int n = pdf.getNumberOfPages();
        for (int i = 0; i < n; i++) {
            try (PDPageContentStream s = new PDPageContentStream(pdf, pdf.getPage(i), PDPageContentStream.AppendMode.APPEND, true)) {
                c = s;
                linea(MARGINE, 32, MARGINE + UTILE, 32);
                scrivi("Copia di consultazione generata da VECTO, non sostituisce l'originale" + riferimenti.get(i),
                        MARGINE, 22, normale, 6.8f, GRIGIO);
                scrivi("Le descrizioni tra parentesi accanto ai codici sono aggiunte per facilitare la lettura.",
                        MARGINE, 13, normale, 6, GRIGIO);
                String pagina = "Pagina " + (i + 1) + " di " + n;
                scrivi(pagina, MARGINE + UTILE - larghezza(pagina, normale, 7), 22, normale, 7, GRIGIO);
            }
        }
    }

    private PDComplexFileSpecification specifica(String nome, byte[] bytes) throws IOException {
        PDEmbeddedFile file = new PDEmbeddedFile(pdf, new ByteArrayInputStream(bytes));
        file.setSize(bytes.length);
        PDComplexFileSpecification spec = new PDComplexFileSpecification();
        spec.setFile(nome);
        spec.setFileUnicode(nome);
        spec.setEmbeddedFile(file);
        spec.setEmbeddedFileUnicode(file);
        return spec;
    }

    private void incorporaAllegati() {
        if (allegati.isEmpty()) return;
        PDEmbeddedFilesNameTreeNode albero = new PDEmbeddedFilesNameTreeNode();
        albero.setNames(allegati);
        PDDocumentNameDictionary nomi = new PDDocumentNameDictionary(pdf.getDocumentCatalog());
        nomi.setEmbeddedFiles(albero);
        pdf.getDocumentCatalog().setNames(nomi);
    }

    // ---------------------------------------------------------------- etichette e codici

    private static final Map<String, String> ETICHETTE = coppie(
        "IdTrasmittente", "Trasmittente", "DatiAnagraficiVettore", "Vettore", "IndirizzoResa", "Resa", "IdPaese", "Paese ID", "IdCodice", "Partita IVA / ID fiscale",
        "ProgressivoInvio", "Progressivo invio", "FormatoTrasmissione", "Formato trasmissione",
        "CodiceDestinatario", "Codice destinatario", "PECDestinatario", "PEC destinatario", "Email", "E-mail",
        "CodiceFiscale", "Codice fiscale", "Sede", "Sede", "NumeroCivico", "Numero civico", "CAP", "CAP",
        "RegimeFiscale", "Regime fiscale", "IscrizioneREA", "REA", "NumeroREA", "Numero REA",
        "DatiRitenuta", "Ritenuta", "TipoRitenuta", "Tipo ritenuta", "ImportoRitenuta", "Importo ritenuta",
        "AliquotaRitenuta", "Aliquota ritenuta %", "CausalePagamento", "Causale pagamento",
        "BolloVirtuale", "Bollo virtuale", "ImportoBollo", "Importo bollo", "TipoCassa", "Tipo cassa",
        "AlCassa", "Aliquota cassa %", "ImportoContributoCassa", "Contributo cassa", "ImponibileCassa", "Imponibile cassa",
        "AliquotaIVA", "IVA %", "Arrotondamento", "Arrotondamento", "Art73", "Art. 73",
        "RiferimentoNumeroLinea", "Riga di riferimento", "IdDocumento", "ID documento", "NumItem", "Numero voce",
        "CodiceCommessaConvenzione", "Commessa / convenzione", "CodiceCUP", "CUP", "CodiceCIG", "CIG",
        "DatiOrdineAcquisto", "Ordini di acquisto", "DatiContratto", "Contratti", "DatiConvenzione", "Convenzioni",
        "DatiRicezione", "Ricezioni", "DatiFattureCollegate", "Fatture collegate", "DatiSAL", "Stato avanzamento lavori",
        "DatiDDT", "Documenti di trasporto (DDT)", "NumeroDDT", "Numero DDT", "DataDDT", "Data DDT",
        "DatiTrasporto", "Dati di trasporto", "FatturaPrincipale", "Fattura principale",
        "TipoCessionePrestazione", "Tipo cessione/prestazione", "CodiceArticolo", "Articolo",
        "CodiceTipo", "Tipo codice", "CodiceValore", "Codice", "DataInizioPeriodo", "Inizio periodo",
        "DataFinePeriodo", "Fine periodo", "AltriDatiGestionali", "Altri dati", "TipoDato", "Tipo dato",
        "RiferimentoTesto", "Testo", "RiferimentoNumero", "Numero", "RiferimentoData", "Data",
        "RiferimentoAmministrazione", "Rif. amministrazione", "ImponibileImporto", "Imponibile",
        "EsigibilitaIVA", "Esigibilità IVA", "RiferimentoNormativo", "Riferimento normativo",
        "SpeseAccessorie", "Spese accessorie", "ModalitaPagamento", "Modalità", "DataScadenzaPagamento", "Scadenza",
        "ImportoPagamento", "Importo", "IBAN", "IBAN", "ABI", "ABI", "CAB", "CAB", "BIC", "BIC",
        "IstitutoFinanziario", "Istituto finanziario", "NomeAttachment", "Nome file", "AlgoritmoCompressione", "Compressione",
        "FormatoAttachment", "Formato", "DescrizioneAttachment", "Descrizione", "Attachment", "Contenuto (testo originale)",
        "TerzoIntermediarioOSoggettoEmittente", "Terzo intermediario / soggetto emittente",
        "RappresentanteFiscale", "Rappresentante fiscale", "SoggettoEmittente", "Soggetto emittente",
        "StabileOrganizzazione", "Stabile organizzazione", "ContattiTrasmittente", "Trasmittente");

    private static String etichetta(String nome) {
        String nota = ETICHETTE.get(nome);
        if (nota != null) return nota;
        String separato = nome.replaceAll("(?<=[a-z0-9])(?=[A-Z])", " ");
        return separato.isEmpty() ? nome : Character.toUpperCase(separato.charAt(0))
                + separato.substring(1).toLowerCase(Locale.ITALY);
    }

    private static final Map<String, Map<String, String>> CODICI = Map.of(
        "TipoDocumento", coppie("TD01", "Fattura", "TD02", "Acconto/anticipo su fattura", "TD03", "Acconto/anticipo su parcella",
            "TD04", "Nota di credito", "TD05", "Nota di debito", "TD06", "Parcella",
            "TD16", "Integrazione fattura reverse charge interno", "TD17", "Integrazione/autofattura acquisto servizi dall'estero",
            "TD18", "Integrazione acquisto beni intracomunitari", "TD19", "Integrazione/autofattura acquisto beni art. 17 c.2",
            "TD20", "Autofattura di regolarizzazione", "TD21", "Autofattura per splafonamento",
            "TD22", "Estrazione beni da deposito IVA", "TD23", "Estrazione beni da deposito IVA con versamento",
            "TD24", "Fattura differita art. 21 c.4 lett. a", "TD25", "Fattura differita art. 21 c.4 terzo periodo",
            "TD26", "Cessione beni ammortizzabili / passaggi interni", "TD27", "Autoconsumo o cessioni gratuite",
            "TD28", "Acquisti da San Marino con IVA", "TD29", "Comunicazione omessa o irregolare fatturazione"),
        "ModalitaPagamento", coppie("MP01", "contanti", "MP02", "assegno", "MP03", "assegno circolare",
            "MP04", "contanti presso Tesoreria", "MP05", "bonifico", "MP06", "vaglia cambiario", "MP07", "bollettino bancario",
            "MP08", "carta di pagamento", "MP09", "RID", "MP10", "RID utenze", "MP11", "RID veloce", "MP12", "RIBA",
            "MP13", "MAV", "MP14", "quietanza erario", "MP15", "giroconto su conti di contabilità speciale",
            "MP16", "domiciliazione bancaria", "MP17", "domiciliazione postale", "MP18", "bollettino di c/c postale",
            "MP19", "SEPA Direct Debit", "MP20", "SEPA Direct Debit CORE", "MP21", "SEPA Direct Debit B2B",
            "MP22", "trattenuta su somme già riscosse", "MP23", "PagoPA"),
        "CondizioniPagamento", coppie("TP01", "pagamento a rate", "TP02", "pagamento completo", "TP03", "anticipo"),
        "Natura", coppie("N1", "escluse art. 15", "N2", "non soggette", "N2.1", "non soggette art. 7-7septies",
            "N2.2", "non soggette, altri casi", "N3", "non imponibili", "N3.1", "non imponibili, esportazioni",
            "N3.2", "non imponibili, cessioni intracomunitarie", "N3.3", "non imponibili, San Marino",
            "N3.4", "non imponibili, assimilate alle esportazioni", "N3.5", "non imponibili, dichiarazioni d'intento",
            "N3.6", "non imponibili, altre operazioni", "N4", "esenti", "N5", "regime del margine / IVA non esposta",
            "N6", "inversione contabile", "N7", "IVA assolta in altro Stato UE"),
        "EsigibilitaIVA", coppie("I", "immediata", "D", "differita", "S", "scissione dei pagamenti"),
        "Tipo", coppie("SC", "sconto", "MG", "maggiorazione"),
        "FormatoTrasmissione", coppie("FPA12", "verso Pubblica Amministrazione", "FPR12", "verso privati"),
        "TipoRitenuta", coppie("RT01", "persone fisiche", "RT02", "persone giuridiche", "RT03", "contributo INPS",
            "RT04", "contributo ENASARCO", "RT05", "contributo ENPAM", "RT06", "altro contributo previdenziale"),
        "SoggettoEmittente", coppie("CC", "cessionario/committente", "TZ", "soggetto terzo")
    );

    private static String decodifica(String nome, String valore) {
        String descrizione = CODICI.getOrDefault(nome, Map.of()).get(valore);
        return descrizione == null ? valore : valore + " (" + descrizione + ")";
    }

    private static Map<String, String> coppie(String... v) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < v.length; i += 2) m.put(v[i], v[i + 1]);
        return m;
    }
}
