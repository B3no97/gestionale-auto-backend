package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazioneConfermaRequest;
import com.example.gestionale_auto.amministrazione.dto.ImportazionePreview;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class ImportazioneDocumentoService {
    private static final long MAX_BYTES = 15L * 1024 * 1024;
    private static final int MAX_PDF_PAGES = 8;
    private static final Pattern DATE = Pattern.compile("\\b(\\d{1,2}[./-]\\d{1,2}[./-]\\d{4}|\\d{4}-\\d{2}-\\d{2})\\b");
    private static final Pattern VIN = Pattern.compile("\\b[A-HJ-NPR-Z0-9]{17}\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PLATE = Pattern.compile("\\b[A-Z]{2}\\d{3}[A-Z]{2}\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern CF = Pattern.compile("\\b[A-Z0-9]{16}\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern VAT = Pattern.compile("(?<!\\d)\\d{11}(?!\\d)");
    private static final Pattern EURO = Pattern.compile("(?:€\\s*)?((?:[0-9]{1,3}(?:[. ][0-9]{3})+|[0-9]+)(?:[,.][0-9]{2})?)\\s*(?:€|EUR)?", Pattern.CASE_INSENSITIVE);

    private final AmministrazioneService amministrazione;

    public ImportazionePreview analizza(MultipartFile file) throws IOException {
        validaFile(file);
        String nome = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (nome.endsWith(".xml")) {
            try (InputStream input = file.getInputStream()) {
                return analizzaXml(input);
            }
        }
        return analizzaPdf(file.getBytes());
    }

    @Transactional
    public DocumentoAmministrativo conferma(ImportazioneConfermaRequest request) {
        return amministrazione.creaDocumentoImportato(request.documento(), request.datiEstratti());
    }

    @Transactional
    public DocumentoAmministrativo conferma(MultipartFile file, ImportazioneConfermaRequest request) throws IOException {
        // Conserva sempre il file sorgente (XML FatturaPA o PDF) insieme ai dati estratti.
        // Il documento e l'allegato vengono creati nella stessa transazione.
        validaFile(file);
        return amministrazione.creaDocumentoImportato(request.documento(), request.datiEstratti(), file);
    }

    private ImportazionePreview analizzaXml(InputStream input) throws IOException {
        try {
            Document xml = leggiXml(input);
            Element root = xml.getDocumentElement();
            if (root == null || !"FatturaElettronica".equals(local(root))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il file XML non è un tracciato FatturaPA riconosciuto");
            }

            Element header = first(root, "FatturaElettronicaHeader");
            List<Element> bodies = elements(root, "FatturaElettronicaBody");
            if (header == null || bodies.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tracciato FatturaPA incompleto");
            if (bodies.size() != 1) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Il file contiene " + bodies.size() + " FatturaElettronicaBody: VECTO importa un solo documento per XML. Separare le fatture prima dell'acquisizione per evitare perdita o aggregazione impropria dei dati.");
            }
            Element body = bodies.get(0);

            Element general = first(body, "DatiGeneraliDocumento");
            Map<String, Object> documento = new LinkedHashMap<>();
            put(documento, "tipoDocumento", value(general, "TipoDocumento"));
            put(documento, "divisa", value(general, "Divisa"));
            put(documento, "data", value(general, "Data"));
            put(documento, "numero", value(general, "Numero"));
            put(documento, "importoTotaleDocumento", value(general, "ImportoTotaleDocumento"));
            documento.put("scontiMaggiorazioniDocumento", elements(general, "ScontoMaggiorazione").stream()
                .map(e -> mappaElemento(e, 0)).toList());
            List<String> causali = values(general, "Causale");
            if (!causali.isEmpty()) documento.put("causale", String.join(" | ", causali));
            // Conserva anche i blocchi FatturaPA opzionali (ordini, contratti, ritenute,
            // bolli, casse previdenziali, DDT, trasporto e altri dati gestionali).
            documento.put("datiGeneraliCompleti", mappaElemento(first(body, "DatiGenerali"), 0));
            documento.put("datiBeniServiziCompleti", mappaElemento(first(body, "DatiBeniServizi"), 0));
            documento.put("datiPagamentoCompleti", mappaElemento(first(body, "DatiPagamento"), 0));
            documento.put("datiTrasmissione", mappaElemento(first(header, "DatiTrasmissione"), 0));
            documento.put("datiTerzoIntermediario", mappaElemento(first(header, "TerzoIntermediarioOSoggettoEmittente"), 0));
            documento.put("xmlCompleto", mappaElemento(root, 0));

            Map<String, Object> cedente = soggetto(first(header, "CedentePrestatore"));
            Map<String, Object> cessionario = soggetto(first(header, "CessionarioCommittente"));
            List<Map<String, Object>> righe = new ArrayList<>();
            Element beni = first(body, "DatiBeniServizi");
            for (Element line : elements(beni, "DettaglioLinee")) {
                Map<String, Object> r = new LinkedHashMap<>();
                put(r, "numero", value(line, "NumeroLinea"));
                put(r, "descrizione", value(line, "Descrizione"));
                put(r, "quantita", value(line, "Quantita"));
                put(r, "unitaMisura", value(line, "UnitaMisura"));
                put(r, "prezzoUnitario", value(line, "PrezzoUnitario"));
                put(r, "scontoMaggiorazione", sconti(line));
                Element articolo = first(line, "CodiceArticolo");
                put(r, "codiceArticolo", value(articolo, "CodiceValore"));
                put(r, "prezzoTotale", value(line, "PrezzoTotale"));
                put(r, "aliquotaIva", value(line, "AliquotaIVA"));
                put(r, "natura", value(line, "Natura"));
                put(r, "tipoCessionePrestazione", value(line, "TipoCessionePrestazione"));
                put(r, "riferimentoAmministrazione", value(line, "RiferimentoAmministrazione"));
                r.put("scontiMaggiorazioniCompleti", elements(line, "ScontoMaggiorazione").stream()
                    .map(e -> mappaElemento(e, 0)).toList());
                r.put("dettaglioXmlOriginale", mappaElemento(line, 0));
                righe.add(r);
            }
            List<Map<String, Object>> iva = new ArrayList<>();
            for (Element summary : elements(beni, "DatiRiepilogo")) {
                Map<String, Object> r = new LinkedHashMap<>();
                put(r, "aliquotaIva", value(summary, "AliquotaIVA"));
                put(r, "natura", value(summary, "Natura"));
                put(r, "imponibile", value(summary, "ImponibileImporto"));
                put(r, "imposta", value(summary, "Imposta"));
                put(r, "speseAccessorie", value(summary, "SpeseAccessorie"));
                put(r, "arrotondamento", value(summary, "Arrotondamento"));
                put(r, "esigibilitaIva", value(summary, "EsigibilitaIVA"));
                put(r, "riferimentoNormativo", value(summary, "RiferimentoNormativo"));
                iva.add(r);
            }
            List<Map<String, Object>> pagamenti = new ArrayList<>();
            for (Element payment : elements(body, "DettaglioPagamento")) {
                Map<String, Object> p = new LinkedHashMap<>();
                put(p, "modalita", value(payment, "ModalitaPagamento"));
                put(p, "dataScadenza", value(payment, "DataScadenzaPagamento"));
                put(p, "importo", value(payment, "ImportoPagamento"));
                put(p, "iban", value(payment, "IBAN"));
                put(p, "istitutoFinanziario", value(payment, "IstitutoFinanziario"));
                put(p, "beneficiario", value(payment, "Beneficiario"));
                pagamenti.add(p);
            }
            String tipoXml = value(general, "TipoDocumento");
            String tipo = "ALTRO";
            if ("TD04".equals(tipoXml)) tipo = "NOTA_CREDITO";
            else if ("TD05".equals(tipoXml)) tipo = "NOTA_DEBITO";
            String direzione = riconosciDirezione(cedente, cessionario);
            documento.put("direzioneSuggerita", direzione);
            if ("VENDITA".equals(direzione) && "ALTRO".equals(tipo)) tipo = "FATTURA_VENDITA";
            else if ("ACQUISTO".equals(direzione) && "ALTRO".equals(tipo)) tipo = "FATTURA_ACQUISTO";
            put(documento, "codiceDestinatario", value(first(header, "DatiTrasmissione"), "CodiceDestinatario"));
            put(documento, "pecDestinatario", value(first(header, "DatiTrasmissione"), "PECDestinatario"));
            List<String> avvisi = new ArrayList<>();
            Map<String, Object> veicolo = new LinkedHashMap<>();
            Element datiVeicoli = first(body, "DatiVeicoli");
            if (datiVeicoli != null) veicolo.put("datiVeicoli", mappaElemento(datiVeicoli, 0));
            String descrizioniRighe = righe.stream().map(r -> Objects.toString(r.get("descrizione"), "")).reduce("", (a, b) -> a + " " + b);
            Matcher targaXml = PLATE.matcher(descrizioniRighe);
            if (targaXml.find()) {
                veicolo.put("targa", targaXml.group().toUpperCase(Locale.ROOT));
                avvisi.add("Targa individuata nel testo descrittivo di una riga: verificare che si riferisca effettivamente al veicolo oggetto del documento.");
            }
            Matcher telaioXml = VIN.matcher(descrizioniRighe);
            if (telaioXml.find()) {
                veicolo.put("telaio", telaioXml.group().toUpperCase(Locale.ROOT));
                avvisi.add("Numero di telaio individuato nella descrizione: verificare il dato sul documento originale.");
            }
            if ("DA_VERIFICARE".equals(direzione)) avvisi.add("Direzione non riconosciuta: nessuna delle parti corrisponde alla P.IVA/CF di M&C Auto (02774460204). Selezionare manualmente acquisto o vendita.");
            if ("ANOMALIA".equals(direzione)) avvisi.add("Anomalia: la P.IVA/CF di M&C Auto compare sia nel cedente sia nel cessionario. Verificare il documento.");
            if (!namespaceCoerente(root)) {
                if (root.getNamespaceURI() == null || root.getNamespaceURI().isBlank()) {
                    avvisi.add("namespace FatturaPA assente: XML accettato per compatibilità con il tracciato legacy, ma la conformità namespace non è verificabile.");
                } else {
                    avvisi.add("Namespace XML misto o non FatturaPA: verificare gli elementi con namespace esterno al tracciato.");
                }
            }
            if (first(root, "Signature") != null) avvisi.add("Il file contiene una firma XML, ma VECTO non ne verifica la validità crittografica.");
            documento.put("versioneParserIva", 4);
            documento.put("conteggioRigheDettaglio", righe.size());
            documento.put("conteggioRiepiloghiIva", iva.size());
            Map<String, Object> quadraturaIva = verificaQuadraturaIva(
                righe, iva, general, first(body, "DatiGenerali"), value(general, "ImportoTotaleDocumento"));
            documento.put("quadraturaIva", quadraturaIva);
            if (!Boolean.TRUE.equals(quadraturaIva.get("coerente"))) {
                avvisi.add("QUADRATURA IVA BLOCCANTE: " + Objects.toString(quadraturaIva.get("motivo"), "verificare XML e riepiloghi.")
                    + " Documento non idoneo a conferma massiva o simulazioni.");
            }
            totali(documento, iva, general, avvisi);
            List<Element> blocchiRitenuta = elements(general, "DatiRitenuta");
            if (!blocchiRitenuta.isEmpty()) {
                documento.put("ritenutePresenti", "true");
                BigDecimal ritenute = sommaValoriCompleti(blocchiRitenuta.stream()
                    .map(ritenuta -> value(ritenuta, "ImportoRitenuta")).toList());
                if (ritenute != null) {
                    documento.put("ritenute", ritenute.toPlainString());
                    avvisi.add("Fattura con ritenuta di " + ritenute.toPlainString() + ": l'importo da pagare può essere inferiore al totale documento.");
                } else {
                    avvisi.add("Sono presenti dati di ritenuta, ma almeno un importo manca o non è valido: la proposta contabile deve essere verificata.");
                }
            }
            verificaPagamenti(documento, pagamenti, avvisi);
            if (!pagamenti.isEmpty()) put(documento, "primaScadenzaPagamento", Objects.toString(pagamenti.get(0).get("dataScadenza"), null));
            if (cedente.isEmpty() || cessionario.isEmpty()) avvisi.add("Verificare i dati delle parti: uno dei soggetti risulta incompleto.");
            return new ImportazionePreview("XML_FATTURAPA", "PARSING_XML", tipo, documento, cedente,
                cessionario, righe, iva, pagamenti, veicolo, null, avvisi);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "XML non leggibile o non conforme al tracciato FatturaPA");
        }
    }


    private Document leggiXml(InputStream input) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        return factory.newDocumentBuilder().parse(input);
    }

    /**
     * Rappresentazione grafica della fattura con tutti i dati dell'XML originale.
     * Il PDF è restituito al client e non viene archiviato.
     */
    public byte[] generaPdfVerificaXml(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleziona un file XML");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Il file non può superare 15 MB");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (!name.endsWith(".xml")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La generazione del PDF di verifica è disponibile per file XML");
        }
        Element root;
        try {
            try (InputStream input = file.getInputStream()) { root = leggiXml(input).getDocumentElement(); }
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "XML non leggibile o non conforme al tracciato FatturaPA");
        }
        if (!"FatturaElettronica".equals(local(root))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il file XML non è un tracciato FatturaPA riconosciuto");
        }
        try {
            return FatturaPdfRenderer.genera(root);
        } catch (FatturaPdfRenderer.TroppePagine e) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "L'XML è troppo esteso per generare il PDF di verifica (massimo 500 pagine)");
        }
    }

    private ImportazionePreview analizzaPdf(byte[] bytes) throws IOException {
        String testo = estraiTestoPdf(bytes);
        String metodo = "PDF_TEXT";
        if (testo == null || testo.replaceAll("\\s", "").length() < 80) {
            testo = eseguiOcr(bytes);
            metodo = "TESSERACT_OCR";
        }
        if (testo == null || testo.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Non è stato possibile leggere il PDF. Verifica che sia leggibile e non protetto.");
        }

        Map<String, Object> doc = new LinkedHashMap<>();
        Map<String, Object> veicolo = new LinkedHashMap<>();
        String dataAtto = valoreEtichetta(testo, "data(?:\\s+dell['’]atto)?|stipulato\\s+il|in\\s+data");
        Matcher date = DATE.matcher(dataAtto == null ? testo : dataAtto);
        if (date.find()) doc.put("data", normalizzaData(date.group(1)));
        String prezzo = importoEtichettato(testo, "prezzo(?:\\s+di\\s+vendita)?|corrispettivo|importo\\s+totale|somma\\s+pattuita");
        if (prezzo != null) doc.put("prezzo", prezzo);
        String pagamento = valoreEtichetta(testo, "modalit[aà]\\s+di\\s+pagamento|pagamento");
        if (pagamento != null) doc.put("modalitaPagamento", pagamento);
        Matcher vin = VIN.matcher(testo);
        if (vin.find()) veicolo.put("telaio", vin.group().toUpperCase(Locale.ROOT));
        Matcher plate = PLATE.matcher(testo);
        if (plate.find()) veicolo.put("targa", plate.group().toUpperCase(Locale.ROOT));
        Matcher cf = CF.matcher(testo);
        if (cf.find()) veicolo.put("codiceFiscaleVenditore", cf.group().toUpperCase(Locale.ROOT));
        Matcher vat = VAT.matcher(testo);
        if (vat.find()) veicolo.put("partitaIva", vat.group());
        put(veicolo, "marca", valoreEtichetta(testo, "marca"));
        put(veicolo, "modello", valoreEtichetta(testo, "modello"));
        put(veicolo, "chilometraggio", valoreEtichetta(testo, "(?:km|chilometraggio)"));
        put(veicolo, "alimentazione", valoreEtichetta(testo, "alimentazione"));
        List<String> importi = new ArrayList<>();
        Matcher euro = EURO.matcher(testo);
        while (euro.find() && importi.size() < 30) importi.add(euro.group(1));
        if (!importi.isEmpty()) doc.put("importiRilevati", importi);

        Map<String, Object> venditore = new LinkedHashMap<>();
        Map<String, Object> acquirente = new LinkedHashMap<>();
        put(venditore, "denominazione", valoreEtichetta(testo, "venditore|alienante|cedente"));
        put(venditore, "codiceFiscale", valoreEtichetta(testo, "codice fiscale venditore|c\\.f\\.\\s*venditore"));
        put(venditore, "indirizzo", valoreEtichetta(testo, "residenza venditore|residente in"));
        put(acquirente, "denominazione", valoreEtichetta(testo, "acquirente|compratore|cessionario"));
        put(acquirente, "codiceFiscale", valoreEtichetta(testo, "codice fiscale acquirente|c\\.f\\.\\s*acquirente"));
        List<String> avvisi = new ArrayList<>();
        avvisi.add("Documento PDF: i dati sono suggerimenti OCR/testuali e devono essere verificati sul documento originale.");
        avvisi.add("Il venditore privato potrebbe essere identificato dal codice fiscale; non viene creata automaticamente un'anagrafica.");
        if (!doc.containsKey("data")) avvisi.add("Data dell'atto non riconosciuta: inserirla manualmente.");
        if (!veicolo.containsKey("targa") && !veicolo.containsKey("telaio")) avvisi.add("Nessuna targa o numero di telaio riconosciuto.");
        return new ImportazionePreview("PDF_ATTO_PRIVATO", metodo, "ATTO_ACQUISTO", doc, venditore,
            acquirente, List.of(), List.of(), List.of(), veicolo, testo.substring(0, Math.min(testo.length(), 30000)), avvisi);
    }

    private String estraiTestoPdf(byte[] bytes) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(bytes)) {
            if (pdf.isEncrypted()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PDF protetto da password non supportato");
            if (pdf.getNumberOfPages() > MAX_PDF_PAGES) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Per l'OCR sono supportate al massimo 8 pagine per documento");
            return new PDFTextStripper().getText(pdf);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PDF non valido o danneggiato");
        }
    }

    private String eseguiOcr(byte[] bytes) throws IOException {
        java.nio.file.Path dir = Files.createTempDirectory("vecto-ocr-");
        try (PDDocument pdf = Loader.loadPDF(bytes)) {
            if (pdf.getNumberOfPages() > MAX_PDF_PAGES) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Per l'OCR sono supportate al massimo 8 pagine per documento");
            PDFRenderer renderer = new PDFRenderer(pdf);
            StringBuilder result = new StringBuilder();
            for (int i = 0; i < pdf.getNumberOfPages(); i++) {
                java.nio.file.Path image = dir.resolve("pagina-" + i + ".png");
                javax.imageio.ImageIO.write(renderer.renderImageWithDPI(i, 220, ImageType.GRAY), "png", image.toFile());
                java.nio.file.Path testoOcr = dir.resolve("pagina-" + i + ".txt");
                Process process;
                try {
                    process = new ProcessBuilder("tesseract", image.toString(), "stdout", "-l", "ita+eng", "--psm", "6")
                        .redirectOutput(testoOcr.toFile())
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start();
                } catch (IOException e) {
                    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Motore OCR Tesseract non installato o non disponibile");
                }
                try {
                    if (!process.waitFor(40, TimeUnit.SECONDS)) {
                        process.destroyForcibly();
                        throw new ResponseStatusException(HttpStatus.REQUEST_TIMEOUT, "OCR troppo lento: riprova con un PDF più leggero");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("OCR interrotto", e);
                }
                if (process.exitValue() != 0) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Motore OCR non disponibile nell'ambiente di esecuzione");
                result.append(Files.readString(testoOcr, StandardCharsets.UTF_8)).append('\n');
            }
            return result.toString();
        } finally {
            try (var files = Files.list(dir)) { files.forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored) {} }); }
            Files.deleteIfExists(dir);
        }
    }

    private static final String IDENTITA_AZIENDA = "02774460204";

    private String riconosciDirezione(Map<String, Object> cedente, Map<String, Object> cessionario) {
        boolean cedenteAzienda = corrispondeAzienda(cedente);
        boolean cessionarioAzienda = corrispondeAzienda(cessionario);
        if (cedenteAzienda && cessionarioAzienda) return "ANOMALIA";
        if (cedenteAzienda) return "VENDITA";
        if (cessionarioAzienda) return "ACQUISTO";
        return "DA_VERIFICARE";
    }

    private boolean corrispondeAzienda(Map<String, Object> soggetto) {
        return IDENTITA_AZIENDA.equals(normalizzaIdentificativo(soggetto.get("partitaIva")))
            || IDENTITA_AZIENDA.equals(normalizzaIdentificativo(soggetto.get("codiceFiscale")));
    }

    private String normalizzaIdentificativo(Object valore) {
        return valore == null ? "" : valore.toString().replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
    }

    private boolean namespaceCoerente(Element root) {
        String namespace = root.getNamespaceURI();
        if (namespace == null || namespace.isBlank()
                || !(namespace.contains("FatturaElettronica") || namespace.contains("/fatture/"))) return false;
        NodeList nodes = root.getElementsByTagName("*");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            // XMLDSig is a valid foreign namespace. Its complete subtree is outside the FatturaPA payload.
            if (isInsideSignature(element)) continue;
            String elementNamespace = element.getNamespaceURI();
            // A prefixed root may legally be paired with unqualified child names in legacy emitters.
            // DOM namespace-aware lookup still resolves the FatturaPA/default-namespace variant.
            if (elementNamespace == null || elementNamespace.isBlank() || namespace.equals(elementNamespace)) continue;
            return false;
        }
        return true;
    }

    private boolean isInsideSignature(Element element) {
        Node current = element;
        while (current instanceof Element parent) {
            if ("Signature".equals(local(parent))
                    && "http://www.w3.org/2000/09/xmldsig#".equals(parent.getNamespaceURI())) return true;
            current = parent.getParentNode();
        }
        return false;
    }

    private void verificaPagamenti(Map<String, Object> documento, List<Map<String, Object>> pagamenti, List<String> avvisi) {
        BigDecimal totalePagamenti = null;
        LocalDate dataDocumento = null;
        try {
            Object data = documento.get("data");
            if (data != null) dataDocumento = LocalDate.parse(data.toString());
        } catch (DateTimeParseException ignored) { }
        for (Map<String, Object> pagamento : pagamenti) {
            totalePagamenti = somma(totalePagamenti, Objects.toString(pagamento.get("importo"), null));
            try {
                String scadenza = Objects.toString(pagamento.get("dataScadenza"), "");
                LocalDate dataScadenza = scadenza.isBlank() ? null : LocalDate.parse(scadenza);
                if (dataDocumento != null && dataScadenza != null && dataScadenza.isBefore(dataDocumento)) {
                    avvisi.add("Scadenza pagamento (" + scadenza + ") antecedente alla data documento (" + dataDocumento + "): verificare.");
                }
            } catch (DateTimeParseException ignored) { }
        }
        BigDecimal totaleDocumento = somma(null, Objects.toString(documento.get("totale"), null));
        BigDecimal ritenute = somma(null, Objects.toString(documento.get("ritenute"), null));
        if (totaleDocumento != null && ritenute != null) totaleDocumento = totaleDocumento.subtract(ritenute);
        if (totalePagamenti != null && totaleDocumento != null
                && totalePagamenti.subtract(totaleDocumento).abs().compareTo(new BigDecimal("0.02")) > 0) {
            avvisi.add("La somma dei pagamenti (" + totalePagamenti.toPlainString() + ") non coincide con il totale documento (" + totaleDocumento.toPlainString() + "): verificare acconti, ritenute o rate.");
        }
    }

    private Map<String, Object> soggetto(Element subject) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (subject == null) return result;
        Element data = first(subject, "DatiAnagrafici");
        Element name = first(data, "Anagrafica");
        put(result, "denominazione", value(name, "Denominazione"));
        put(result, "nome", value(name, "Nome"));
        put(result, "cognome", value(name, "Cognome"));
        Element vat = first(data, "IdFiscaleIVA");
        put(result, "idPaese", value(vat, "IdPaese"));
        put(result, "partitaIva", value(vat, "IdCodice"));
        put(result, "codiceFiscale", value(data, "CodiceFiscale"));
        put(result, "regimeFiscale", value(data, "RegimeFiscale"));
        Element rea = first(data, "IscrizioneREA");
        if (rea != null) result.put("iscrizioneREA", mappaElemento(rea, 0));
        Element stabile = first(subject, "StabileOrganizzazione");
        if (stabile != null) result.put("stabileOrganizzazione", mappaElemento(stabile, 0));
        Element rappresentante = first(subject, "RappresentanteFiscale");
        if (rappresentante != null) result.put("rappresentanteFiscale", mappaElemento(rappresentante, 0));
        Element address = first(subject, "Sede");
        put(result, "indirizzo", value(address, "Indirizzo"));
        put(result, "numeroCivico", value(address, "NumeroCivico"));
        put(result, "cap", value(address, "CAP"));
        put(result, "comune", value(address, "Comune"));
        put(result, "provincia", value(address, "Provincia"));
        put(result, "nazione", value(address, "Nazione"));
        Element contatti = first(subject, "Contatti");
        put(result, "telefono", value(contatti, "Telefono"));
        put(result, "email", value(contatti, "Email"));
        put(result, "fax", value(contatti, "Fax"));
        if (contatti != null) result.put("contattiCompleti", mappaElemento(contatti, 0));
        if (address != null) result.put("sedeCompleta", mappaElemento(address, 0));
        return result;
    }

    /** Sconti e maggiorazioni di riga, anche più di uno (es. "Sconto 10.00%; Sconto 5.00"). */
    private String sconti(Element line) {
        List<String> voci = new ArrayList<>();
        for (Element s : elements(line, "ScontoMaggiorazione")) {
            String percentuale = value(s, "Percentuale");
            String importo = value(s, "Importo");
            String voce = "MG".equals(value(s, "Tipo")) ? "Maggiorazione" : "Sconto";
            if (percentuale != null) voce += " " + percentuale + "%";
            if (importo != null) voce += " " + importo;
            voci.add(voce);
        }
        return String.join("; ", voci);
    }

    /**
     * Riconcilia i gruppi IVA con DettaglioLinee usando esclusivamente PrezzoTotale
     * (già al netto di sconti/maggiorazioni di riga). PrezzoUnitario non è mai sommato.
     * Le righe non espongono EsigibilitaIVA: il confronto è quindi per aliquota+Natura,
     * mentre il raggruppamento fiscale completo conserva anche l'esigibilità.
     */
    private Map<String, Object> verificaQuadraturaIva(List<Map<String, Object>> righe,
            List<Map<String, Object>> riepiloghi, Element datiGeneraliDocumento,
            Element datiGenerali, String totaleDichiarato) {
        BigDecimal tolleranza = new BigDecimal("0.02");
        Map<String, BigDecimal> imponibiliRighe = new LinkedHashMap<>();
        Map<String, BigDecimal> imponibiliRiepiloghi = new LinkedHashMap<>();
        Map<String, BigDecimal> spesePerGruppo = new LinkedHashMap<>();
        List<String> anomalie = new ArrayList<>();
        int righeValide = 0;
        for (Map<String, Object> line : righe) {
            String key = chiaveIva(line.get("aliquotaIva"), line.get("natura"));
            BigDecimal prezzoTotale = decimaleEstratto(Objects.toString(line.get("prezzoTotale"), null));
            if (prezzoTotale == null) {
                anomalie.add("DettaglioLinea " + Objects.toString(line.get("numero"), "?")
                    + " senza PrezzoTotale numerico: non è consentito ricostruirlo da PrezzoUnitario × Quantita.");
                continue;
            }
            imponibiliRighe.merge(key, prezzoTotale, BigDecimal::add);
            righeValide++;
        }
        BigDecimal imponibileRiepiloghi = BigDecimal.ZERO;
        BigDecimal impostaRiepiloghi = BigDecimal.ZERO;
        BigDecimal arrotondamenti = BigDecimal.ZERO;
        BigDecimal speseAccessorie = BigDecimal.ZERO;
        boolean riepiloghiCompleti = !riepiloghi.isEmpty();
        for (Map<String, Object> summary : riepiloghi) {
            String key = chiaveIva(summary.get("aliquotaIva"), summary.get("natura"));
            BigDecimal base = decimaleEstratto(Objects.toString(summary.get("imponibile"), null));
            BigDecimal tax = decimaleEstratto(Objects.toString(summary.get("imposta"), null));
            BigDecimal summaryRate = decimaleEstratto(Objects.toString(summary.get("aliquotaIva"), null));
            if (Objects.toString(summary.get("natura"), "").trim().toUpperCase(Locale.ROOT).startsWith("N1")
                    && summaryRate != null && summaryRate.signum() > 0) {
                riepiloghiCompleti = false;
                anomalie.add("Natura N1 con AliquotaIVA positiva: codice Natura e aliquota incompatibili; revisione manuale obbligatoria.");
            }
            BigDecimal spese = decimaleEstratto(Objects.toString(summary.get("speseAccessorie"), null));
            BigDecimal rounding = decimaleEstratto(Objects.toString(summary.get("arrotondamento"), null));
            if (base == null || tax == null) {
                riepiloghiCompleti = false;
                anomalie.add("DatiRiepilogo " + key + " con imponibile o imposta assente/non numerica.");
                continue;
            }
            imponibileRiepiloghi = imponibileRiepiloghi.add(base);
            impostaRiepiloghi = impostaRiepiloghi.add(tax);
            if (spese != null) {
                speseAccessorie = speseAccessorie.add(spese);
                spesePerGruppo.merge(key, spese, BigDecimal::add);
            }
            if (rounding != null) arrotondamenti = arrotondamenti.add(rounding);
            imponibiliRiepiloghi.merge(key, base, BigDecimal::add);
        }
        int anomaliePrimaCassa = anomalie.size();
        List<Map<String, Object>> componentiCassa = estraiCassePrevidenziali(datiGeneraliDocumento, anomalie);
        Map<String, BigDecimal> cassaPerGruppo = new LinkedHashMap<>();
        BigDecimal cassa = BigDecimal.ZERO;
        boolean cassaCompleta = anomalie.size() == anomaliePrimaCassa;
        Set<String> firmeCassa = new LinkedHashSet<>();
        for (Map<String, Object> componente : componentiCassa) {
            String key = Objects.toString(componente.get("chiaveAliquotaNatura"), "");
            BigDecimal amount = (BigDecimal) componente.get("importo");
            String signature = key + "|" + amount.toPlainString();
            if (!firmeCassa.add(signature)) {
                cassaCompleta = false;
                anomalie.add("DatiCassaPrevidenziale duplicato: componente identica ripetuta; attribuzione bloccata.");
                continue;
            }
            cassa = cassa.add(amount);
            cassaPerGruppo.merge(key, amount, BigDecimal::add);
        }
        Set<String> chiavi = new LinkedHashSet<>();
        chiavi.addAll(imponibiliRighe.keySet());
        chiavi.addAll(imponibiliRiepiloghi.keySet());
        chiavi.addAll(cassaPerGruppo.keySet());
        List<Map<String, Object>> gruppi = new ArrayList<>();
        boolean righeCoerenti = righeValide == righe.size() && !righe.isEmpty();
        for (String key : chiavi) {
            BigDecimal righeNetto = imponibiliRighe.getOrDefault(key, BigDecimal.ZERO);
            BigDecimal spese = spesePerGruppo.getOrDefault(key, BigDecimal.ZERO);
            BigDecimal cassaGruppo = cassaPerGruppo.getOrDefault(key, BigDecimal.ZERO);
            BigDecimal riepilogo = imponibiliRiepiloghi.getOrDefault(key, BigDecimal.ZERO);
            BigDecimal deltaBase = righeNetto.subtract(riepilogo);
            BigDecimal deltaSpese = righeNetto.add(spese).subtract(riepilogo);
            BigDecimal deltaCassa = righeNetto.add(spese).add(cassaGruppo).subtract(riepilogo);
            boolean baseGiaInclusa = deltaBase.abs().compareTo(tolleranza) <= 0;
            boolean speseGiaIncluse = !baseGiaInclusa && deltaSpese.abs().compareTo(tolleranza) <= 0;
            boolean cassaDaAggiungere = !baseGiaInclusa && !speseGiaIncluse
                && deltaCassa.abs().compareTo(tolleranza) <= 0;
            boolean gruppoCoerente = baseGiaInclusa || speseGiaIncluse || cassaDaAggiungere;
            BigDecimal delta = baseGiaInclusa ? deltaBase : speseGiaIncluse ? deltaSpese : deltaCassa;
            Map<String, Object> gruppo = new LinkedHashMap<>();
            gruppo.put("chiaveAliquotaNatura", key);
            gruppo.put("imponibileDettaglioLinee", righeNetto);
            gruppo.put("speseAccessorieRiepilogo", spese);
            gruppo.put("speseAccessorieGiaIncluseNelleRighe", baseGiaInclusa);
            gruppo.put("cassaPrevidenzialeEsplicita", cassaGruppo);
            gruppo.put("cassaPrevidenzialeGiaInclusaNelleRighe", baseGiaInclusa || speseGiaIncluse);
            gruppo.put("cassaPrevidenzialeDaAggiungere", cassaDaAggiungere ? cassaGruppo : BigDecimal.ZERO);
            gruppo.put("imponibileRiepilogo", riepilogo);
            gruppo.put("differenza", delta);
            gruppo.put("coerente", gruppoCoerente && cassaCompleta);
            gruppi.add(gruppo);
            if (!gruppoCoerente) {
                righeCoerenti = false;
                anomalie.add("Gruppo " + key + ": DettaglioLinee " + righeNetto.toPlainString()
                    + ", spese accessorie " + spese.toPlainString() + " e cassa " + cassaGruppo.toPlainString()
                    + " non quadra con DatiRiepilogo " + riepilogo.toPlainString()
                    + " (delta base " + deltaBase.toPlainString() + ", con spese " + deltaSpese.toPlainString()
                    + ", con cassa " + deltaCassa.toPlainString() + ").");
            }
        }
        if (!riepiloghiCompleti || !cassaCompleta) righeCoerenti = false;
        BigDecimal bollo = sommaComponenti(datiGeneraliDocumento, "DatiBollo", "ImportoBollo");
        boolean bolloCompleto = bollo != null;
        if (!bolloCompleto) { anomalie.add("ImportoBollo presente ma non numerico."); bollo = BigDecimal.ZERO; }
        BigDecimal totale = decimaleEstratto(totaleDichiarato);
        BigDecimal baseTotale = imponibileRiepiloghi.add(impostaRiepiloghi).add(arrotondamenti);
        List<Map<String, Object>> candidatiTotale = new ArrayList<>();
        if (totale != null && bolloCompleto) {
            boolean[] bolloOpzioni = bollo.signum() == 0 ? new boolean[]{false} : new boolean[]{false, true};
            for (boolean aggiungiBollo : bolloOpzioni) {
                BigDecimal candidate = baseTotale.add(aggiungiBollo ? bollo : BigDecimal.ZERO);
                if (candidate.subtract(totale).abs().compareTo(tolleranza) <= 0) {
                    candidatiTotale.add(Map.of("totale", candidate, "bolloAggiunto", aggiungiBollo, "cassaAggiunta", false));
                }
            }
        }
        boolean totaleCoerente = candidatiTotale.size() == 1;
        BigDecimal calcolato = candidatiTotale.size() == 1
            ? (BigDecimal) candidatiTotale.get(0).get("totale") : baseTotale;
        BigDecimal deltaTotale = totale == null ? null : calcolato.subtract(totale);
        if (!totaleCoerente) anomalie.add(totale == null
            ? "ImportoTotaleDocumento assente o non numerico."
            : candidatiTotale.size() > 1
                ? "Quadratura totale ambigua: più combinazioni di bollo/cassa coincidono con ImportoTotaleDocumento."
                : "ImportoTotaleDocumento non coincide con imponibili+imposte+arrotondamenti e componenti esplicite; differenza "
                    + deltaTotale.toPlainString() + ".");
        Map<String, Object> result = new LinkedHashMap<>();
        BigDecimal ritenute = sommaComponenti(datiGeneraliDocumento, "DatiRitenuta", "ImportoRitenuta");
        boolean ritenutePresenti = !elements(datiGeneraliDocumento, "DatiRitenuta").isEmpty();
        if (ritenute == null && ritenutePresenti) anomalie.add("DatiRitenuta presente ma importo incompleto/non numerico: netto da pagare non calcolabile.");
        BigDecimal ritenuteValide = ritenute == null ? BigDecimal.ZERO : ritenute;
        BigDecimal nettoDaPagare = totale == null || (ritenute == null && ritenutePresenti)
            ? null : totale.subtract(ritenuteValide);
        List<Map<String, Object>> scontiDocumento = elements(datiGeneraliDocumento, "ScontoMaggiorazione").stream().map(e -> {
            Map<String, Object> item = new LinkedHashMap<>();
            put(item, "tipo", value(e, "Tipo"));
            put(item, "percentuale", value(e, "Percentuale"));
            put(item, "importo", value(e, "Importo"));
            return item;
        }).toList();
        List<Map<String, Object>> righeConTipoCessione = new ArrayList<>();
        for (Map<String, Object> line : righe) {
            String tipoCessione = Objects.toString(line.get("tipoCessionePrestazione"), "").trim();
            if (!tipoCessione.isBlank()) {
                Map<String, Object> detail = new LinkedHashMap<>();
                detail.put("numeroLinea", Objects.toString(line.get("numero"), "?"));
                detail.put("tipoCessionePrestazione", tipoCessione);
                detail.put("inclusaNelCalcolo", true);
                detail.put("nota", "Metadato conservato; non esclude automaticamente il PrezzoTotale dal calcolo.");
                righeConTipoCessione.add(detail);
            }
        }
        result.put("versione", 4);
        result.put("numeroRiepiloghi", riepiloghi.size());
        result.put("numeroRigheDettaglio", righe.size());
        result.put("numeroRigheDettaglioConPrezzoTotale", righeValide);
        result.put("imponibileRiepiloghi", imponibileRiepiloghi);
        result.put("impostaRiepiloghi", impostaRiepiloghi);
        result.put("arrotondamentoRiepiloghi", arrotondamenti);
        result.put("speseAccessorieRiepiloghi", speseAccessorie);
        result.put("bolloEsplicito", bollo);
        result.put("cassaEsplicita", cassa);
        result.put("componentiCassaPrevidenziale", componentiCassa);
        result.put("cassaPrevidenzialeAttribuzioneCompleta", cassaCompleta);
        result.put("ritenutePresenti", ritenutePresenti);
        result.put("ritenute", ritenute);
        result.put("nettoDaPagareStimato", nettoDaPagare);
        result.put("scontiMaggiorazioniDocumento", scontiDocumento);
        result.put("righeConTipoCessionePrestazione", righeConTipoCessione);
        result.put("formulaTotale", "Somma per ogni DatiRiepilogo di ImponibileImporto + Imposta + Arrotondamento; bollo/cassa sono esposti separatamente e non sommati se già compresi nei riepiloghi; DatiRitenuta riduce soltanto il netto da pagare, non ImportoTotaleDocumento. Gli sconti/maggiorazioni sono conservati come evidenza, senza riapplicarli a PrezzoTotale.");
        result.put("totaleCalcolato", calcolato);
        result.put("totaleDichiarato", totale);
        result.put("differenzaTotale", deltaTotale);
        result.put("componentiTotale", candidatiTotale.size() == 1 ? candidatiTotale.get(0) : Map.of("esito", "NON_RICONCILIATO_O_AMBIGUO"));
        result.put("gruppi", gruppi);
        result.put("tolleranza", tolleranza);
        result.put("coerenteRigheRiepiloghi", righeCoerenti);
        result.put("coerenteTotaleDocumento", totaleCoerente);
        result.put("coerente", righeCoerenti && totaleCoerente);
        result.put("statoQuadratura", righeCoerenti && totaleCoerente ? "COERENTE" : "NON_COHERENTE");
        result.put("tolleranzaDocumentata", "0,02 EUR assoluti per gruppo IVA e totale documento; non compensa differenze superiori e non forza mai lo stato coerente.");
        result.put("anomalie", anomalie);
        result.put("motivo", anomalie.isEmpty() ? "Quadratura XML coerente entro 0,02 EUR." : String.join(" ", anomalie));
        return result;
    }

    private List<Map<String, Object>> estraiCassePrevidenziali(Element general, List<String> anomalie) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Element block : elements(general, "DatiCassaPrevidenziale")) {
            BigDecimal amount = decimaleEstratto(value(block, "ImportoContributoCassa"));
            BigDecimal rate = decimaleEstratto(value(block, "AliquotaIVA"));
            String nature = value(block, "Natura");
            if (amount == null || rate == null || (rate.signum() == 0 && (nature == null || nature.isBlank()))) {
                anomalie.add("DatiCassaPrevidenziale incompleto: ImportoContributoCassa, AliquotaIVA e Natura per aliquota zero devono essere numerici/presenti; attribuzione bloccata.");
                continue;
            }
            String key = chiaveIva(rate, nature);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("aliquotaIva", rate);
            item.put("natura", nature == null ? "" : nature.trim().toUpperCase(Locale.ROOT));
            item.put("chiaveAliquotaNatura", key);
            item.put("importo", amount);
            result.add(item);
        }
        return result;
    }

    private BigDecimal sommaComponenti(Element parent, String block, String amount) {
        BigDecimal sum = BigDecimal.ZERO;
        List<Element> values = elements(parent, block);
        for (Element value : values) {
            BigDecimal parsed = decimaleEstratto(value(value, amount));
            if (parsed == null) return null;
            sum = sum.add(parsed);
        }
        return sum;
    }

    private String chiaveIva(Object aliquota, Object natura) {
        BigDecimal rate = decimaleEstratto(Objects.toString(aliquota, null));
        String rateKey = rate == null ? "ALIQUOTA_ASSENTE" : rate.stripTrailingZeros().toPlainString();
        String natureKey = Objects.toString(natura, "").trim().toUpperCase(Locale.ROOT);
        return rateKey + "|" + (natureKey.isBlank() ? "NATURA_ASSENTE" : natureKey);
    }

    /** Conserva soltanto totali estratti completi; non ricostruisce il totale documento. */
    private void totali(Map<String, Object> documento, List<Map<String, Object>> iva, Element general, List<String> avvisi) {
        BigDecimal imponibile = sommaRiepiloghiCompleti(iva, "imponibile");
        BigDecimal imposta = sommaRiepiloghiCompleti(iva, "imposta");
        if (imponibile != null) documento.put("imponibile", imponibile.toPlainString());
        else if (!iva.isEmpty()) avvisi.add("I riepiloghi IVA non contengono tutti gli imponibili validi: il totale imponibile resta non disponibile.");
        if (imposta != null) documento.put("imposta", imposta.toPlainString());
        else if (!iva.isEmpty()) avvisi.add("I riepiloghi IVA non contengono tutte le imposte valide: il totale IVA resta non disponibile.");

        String valoreDichiarato = value(general, "ImportoTotaleDocumento");
        BigDecimal dichiarato = decimaleEstratto(valoreDichiarato);
        if (dichiarato == null) {
            avvisi.add(valoreDichiarato == null || valoreDichiarato.isBlank()
                ? "Il totale documento non è indicato nell'XML: resta non disponibile e non viene ricostruito dai riepiloghi IVA."
                : "Il totale documento indicato nell'XML non è numerico: resta non disponibile e deve essere verificato.");
            return;
        }
        documento.put("totale", dichiarato.toPlainString());
        if (imponibile != null && imposta != null) {
            BigDecimal calcolato = imponibile.add(imposta);
            @SuppressWarnings("unchecked")
            Map<String, Object> quadratura = (Map<String, Object>) documento.get("quadraturaIva");
            boolean quadraturaCompleta = quadratura != null && Boolean.TRUE.equals(quadratura.get("coerente"));
            if (calcolato.subtract(dichiarato).abs().compareTo(new BigDecimal("0.02")) > 0 && !quadraturaCompleta) {
                avvisi.add("Il totale documento (" + dichiarato.toPlainString() + ") è diverso dalla somma semplice di imponibile + imposta ("
                    + calcolato.toPlainString() + "): la quadratura dettagliata considera spese, arrotondamenti, bollo e cassa espliciti.");
            }
        }
    }

    private BigDecimal sommaRiepiloghiCompleti(List<Map<String, Object>> righe, String campo) {
        if (righe.isEmpty()) return null;
        List<String> valori = righe.stream().map(riga -> (String) riga.get(campo)).toList();
        return sommaValoriCompleti(valori);
    }

    private BigDecimal sommaValoriCompleti(List<String> valori) {
        if (valori.isEmpty()) return null;
        BigDecimal totale = BigDecimal.ZERO;
        for (String valore : valori) {
            BigDecimal numero = decimaleEstratto(valore);
            if (numero == null) return null;
            totale = totale.add(numero);
        }
        return totale;
    }

    private BigDecimal decimaleEstratto(String valore) {
        if (valore == null || valore.isBlank()) return null;
        try {
            return new BigDecimal(valore.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private BigDecimal somma(BigDecimal totale, String valore) {
        if (valore == null || valore.isBlank()) return totale;
        try {
            BigDecimal numero = new BigDecimal(valore.trim());
            return totale == null ? numero : totale.add(numero);
        } catch (NumberFormatException e) {
            return totale;
        }
    }

    private void validaFile(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleziona un file");
        if (file.getSize() > MAX_BYTES) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Il file non può superare 15 MB");
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (!name.endsWith(".xml") && !name.endsWith(".pdf")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Carica un XML FatturaPA o un PDF");
    }

    private String local(Element element) {
        return element.getLocalName() == null ? element.getNodeName() : element.getLocalName();
    }

    private Element first(Element parent, String name) {
        if (parent == null) return null;
        NodeList nodes = parent.getElementsByTagNameNS("*", name);
        if (nodes.getLength() > 0) return (Element) nodes.item(0);
        nodes = parent.getElementsByTagName(name);
        return nodes.getLength() > 0 ? (Element) nodes.item(0) : null;
    }

    private List<Element> elements(Element parent, String name) {
        List<Element> result = new ArrayList<>();
        if (parent == null) return result;
        NodeList nodes = parent.getElementsByTagNameNS("*", name);
        if (nodes.getLength() == 0) nodes = parent.getElementsByTagName(name);
        for (int i = 0; i < nodes.getLength(); i++) result.add((Element) nodes.item(i));
        return result;
    }

    private Object mappaElemento(Element element, int profondita) {
        if (element == null) return Map.of();
        if (profondita > 12) return element.getTextContent().trim();
        Map<String, Object> values = new LinkedHashMap<>();
        String nomeElemento = local(element);
        if (Set.of("Attachment", "SignatureValue", "X509Certificate", "EncapsulatedTimeStamp").contains(nomeElemento)) {
            values.put("_contenutoBinarioNonArchiviato", true);
            values.put("_lunghezzaCaratteri", element.getTextContent().trim().length());
            return values;
        }
        if (element.getNamespaceURI() != null) values.put("_namespace", element.getNamespaceURI());
        if (element.getNodeName() != null && !element.getNodeName().equals(local(element))) values.put("_nomeQualificato", element.getNodeName());
        Map<String, String> attributes = new LinkedHashMap<>();
        NamedNodeMap attrs = element.getAttributes();
        for (int i = 0; i < attrs.getLength(); i++) {
            Node attr = attrs.item(i);
            String uri = attr.getNamespaceURI();
            if (uri == null || !uri.equals("http://www.w3.org/2000/xmlns/")) {
                attributes.put(attr.getNodeName(), attr.getNodeValue());
            }
        }
        if (!attributes.isEmpty()) values.put("_attributi", attributes);
        NodeList children = element.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() != Node.ELEMENT_NODE) continue;
            Element child = (Element) node;
            String key = local(child);
            boolean hasElement = false;
            NodeList nested = child.getChildNodes();
            for (int j = 0; j < nested.getLength(); j++) {
                if (nested.item(j).getNodeType() == Node.ELEMENT_NODE) {
                    hasElement = true;
                    break;
                }
            }
            Object value = hasElement || child.hasAttributes()
                ? mappaElemento(child, profondita + 1)
                : child.getTextContent().trim();
            if (!values.containsKey(key)) {
                values.put(key, value);
            } else if (values.get(key) instanceof List<?> existing) {
                @SuppressWarnings("unchecked")
                List<Object> repeated = (List<Object>) existing;
                repeated.add(value);
            } else {
                List<Object> repeated = new ArrayList<>();
                repeated.add(values.get(key));
                repeated.add(value);
                values.put(key, repeated);
            }
        }
        StringBuilder directText = new StringBuilder();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() == Node.TEXT_NODE || node.getNodeType() == Node.CDATA_SECTION_NODE) directText.append(node.getNodeValue());
        }
        if (!directText.toString().isBlank()) values.put("_testo", directText.toString().trim());
        return values;
    }

    private String value(Element parent, String name) {
        Element child = first(parent, name);
        return child == null ? null : child.getTextContent().trim();
    }

    private List<String> values(Element parent, String name) {
        return elements(parent, name).stream().map(Node::getTextContent).map(String::trim).filter(s -> !s.isBlank()).toList();
    }

    private void put(Map<String, Object> map, String key, String value) {
        if (value != null && !value.isBlank()) map.put(key, value);
    }

    private String valoreEtichetta(String testo, String etichette) {
        Pattern pattern = Pattern.compile("(?i)^\\s*(?:" + etichette + ")\\s*[:\\\\-]\\s*(.{2,180})$");
        for (String line : testo.split("\\R")) {
            Matcher matcher = pattern.matcher(line.trim());
            if (matcher.find()) return matcher.group(1).trim();
        }
        return null;
    }

    private String importoEtichettato(String testo, String etichette) {
        for (String line : testo.split("\\R")) {
            if (Pattern.compile("(?i)\\b(?:" + etichette + ")\\b").matcher(line).find()) {
                Matcher matcher = EURO.matcher(line);
                if (matcher.find()) return matcher.group(1);
            }
        }
        return null;
    }

    private String normalizzaData(String value) {
        try {
            if (value.matches("\\d{4}-\\d{2}-\\d{2}")) return LocalDate.parse(value).toString();
            DateTimeFormatter f = DateTimeFormatter.ofPattern(value.contains(".") ? "d.M.uuuu" : value.contains("/") ? "d/M/uuuu" : "d-M-uuuu");
            return LocalDate.parse(value, f).toString();
        } catch (DateTimeParseException e) {
            return value;
        }
    }
}
