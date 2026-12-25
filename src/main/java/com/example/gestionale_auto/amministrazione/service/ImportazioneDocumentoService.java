package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazioneConfermaRequest;
import com.example.gestionale_auto.amministrazione.dto.ImportazionePreview;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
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
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.charset.Charset;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class ImportazioneDocumentoService {
    private static final long MAX_BYTES = 15L * 1024 * 1024;
    private static final int MAX_PDF_PAGES = 8;
    private static final int MAX_XML_PDF_PAGES = 500;
    private static final Pattern DATE = Pattern.compile("\\b(\\d{1,2}[./-]\\d{1,2}[./-]\\d{4}|\\d{4}-\\d{2}-\\d{2})\\b");
    private static final Pattern VIN = Pattern.compile("\\b[A-HJ-NPR-Z0-9]{17}\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PLATE = Pattern.compile("\\b[A-Z]{2}\\d{3}[A-Z]{2}\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern CF = Pattern.compile("\\b[A-Z0-9]{16}\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern VAT = Pattern.compile("(?<!\\d)\\d{11}(?!\\d)");
    private static final Pattern EURO = Pattern.compile("(?:€\\s*)?([0-9]{1,3}(?:[. ][0-9]{3})*(?:[,.][0-9]{2})?|[0-9]+(?:[,.][0-9]{2})?)\\s*(?:€|EUR)?", Pattern.CASE_INSENSITIVE);

    private final AmministrazioneService amministrazione;

    public ImportazionePreview analizza(MultipartFile file) throws IOException {
        validaFile(file);
        String nome = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (nome.endsWith(".xml")) return analizzaXml(file.getBytes());
        return analizzaPdf(file.getBytes());
    }

    @Transactional
    public DocumentoAmministrativo conferma(MultipartFile file, ImportazioneConfermaRequest request) throws IOException {
        validaFile(file);
        return amministrazione.creaDocumentoImportato(request.documento(), request.datiEstratti(), file);
    }

    private ImportazionePreview analizzaXml(byte[] bytes) throws IOException {
        try {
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
            Document xml = factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
            Element root = xml.getDocumentElement();
            if (root == null || !"FatturaElettronica".equals(local(root))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il file XML non è un tracciato FatturaPA riconosciuto");
            }

            Element header = first(root, "FatturaElettronicaHeader");
            Element body = first(root, "FatturaElettronicaBody");
            if (header == null || body == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tracciato FatturaPA incompleto");

            Element general = first(body, "DatiGeneraliDocumento");
            Map<String, Object> documento = new LinkedHashMap<>();
            put(documento, "tipoDocumento", value(general, "TipoDocumento"));
            put(documento, "divisa", value(general, "Divisa"));
            put(documento, "data", value(general, "Data"));
            put(documento, "numero", value(general, "Numero"));
            put(documento, "importoTotaleDocumento", value(general, "ImportoTotaleDocumento"));
            List<String> causali = values(general, "Causale");
            if (!causali.isEmpty()) documento.put("causale", String.join(" | ", causali));
            // Conserva anche i blocchi FatturaPA opzionali (ordini, contratti, ritenute,
            // bolli, casse previdenziali, DDT, trasporto e altri dati gestionali).
            documento.put("datiGeneraliCompleti", mappaElemento(first(body, "DatiGenerali"), 0));
            documento.put("datiBeniServiziCompleti", mappaElemento(first(body, "DatiBeniServizi"), 0));
            documento.put("datiPagamentoCompleti", mappaElemento(first(body, "DatiPagamento"), 0));
            documento.put("datiTrasmissione", mappaElemento(first(header, "DatiTrasmissione"), 0));
            documento.put("datiTerzoIntermediario", mappaElemento(first(header, "TerzoIntermediarioOSoggettoEmittente"), 0));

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
                put(r, "scontoMaggiorazione", value(line, "PercentualeSconto"));
                put(r, "prezzoTotale", value(line, "PrezzoTotale"));
                put(r, "aliquotaIva", value(line, "AliquotaIVA"));
                put(r, "natura", value(line, "Natura"));
                righe.add(r);
            }
            List<Map<String, Object>> iva = new ArrayList<>();
            for (Element summary : elements(beni, "DatiRiepilogo")) {
                Map<String, Object> r = new LinkedHashMap<>();
                put(r, "aliquotaIva", value(summary, "AliquotaIVA"));
                put(r, "natura", value(summary, "Natura"));
                put(r, "imponibile", value(summary, "ImponibileImporto"));
                put(r, "imposta", value(summary, "Imposta"));
                put(r, "esigibilitaIva", value(summary, "EsigibilitaIVA"));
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
                pagamenti.add(p);
            }
            String tipo = "FATTURA_ACQUISTO";
            String tipoXml = value(general, "TipoDocumento");
            if ("TD04".equals(tipoXml)) tipo = "NOTA_CREDITO";
            else if ("TD05".equals(tipoXml)) tipo = "NOTA_DEBITO";
            List<String> avvisi = new ArrayList<>();
            if (cedente.isEmpty() || cessionario.isEmpty()) avvisi.add("Verificare i dati delle parti: uno dei soggetti risulta incompleto.");
            avvisi.add("Verificare se la fattura è di acquisto o di vendita prima della registrazione.");
            return new ImportazionePreview("XML_FATTURAPA", "PARSING_XML", tipo, documento, cedente,
                cessionario, righe, iva, pagamenti, Map.of(), null, avvisi);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "XML non leggibile o non conforme al tracciato FatturaPA");
        }
    }


    /**
     * Crea una copia PDF leggibile del contenuto XML ricevuto.
     * Il testo XML non viene normalizzato né serializzato nuovamente: si usa la
     * codifica dichiarata nel documento e si mantengono ordine, tag, attributi e valori.
     * La resa grafica è raster per supportare anche caratteri Unicode non coperti
     * dai font standard PDF. Il PDF è restituito al client e non viene archiviato.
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

        byte[] xmlBytes = file.getBytes();
        String xmlText = decodificaXml(xmlBytes);
        if (xmlText.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il file XML è vuoto");
        }

        final int scale = 2;
        final int pageWidth = 595;
        final int pageHeight = 842;
        final int margin = 34;
        final int fontSize = 8;
        final int lineHeight = 11;
        final int imageWidth = pageWidth * scale;
        final int imageHeight = pageHeight * scale;
        List<String> lines = new ArrayList<>();
        Font font = new Font(Font.MONOSPACED, Font.PLAIN, fontSize * scale);
        BufferedImage metricsImage = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        Graphics2D metricsGraphics = metricsImage.createGraphics();
        metricsGraphics.setFont(font);
        FontMetrics metrics = metricsGraphics.getFontMetrics();
        int maxWidth = (pageWidth - margin * 2) * scale;
        for (String sourceLine : xmlText.split("\\R", -1)) {
            String line = sourceLine.replace("\\t", "    ");
            if (line.isEmpty()) {
                lines.add("");
                continue;
            }
            StringBuilder part = new StringBuilder();
            int currentWidth = 0;
            for (int offset = 0; offset < line.length();) {
                int codePoint = line.codePointAt(offset);
                String character = new String(Character.toChars(codePoint));
                int characterWidth = metrics.stringWidth(character);
                if (currentWidth + characterWidth > maxWidth && !part.isEmpty()) {
                    lines.add(part.toString());
                    part.setLength(0);
                    currentWidth = 0;
                }
                part.append(character);
                currentWidth += characterWidth;
                offset += Character.charCount(codePoint);
            }
            lines.add(part.toString());
        }
        metricsGraphics.dispose();

        int linesPerPage = (pageHeight - margin * 2) / lineHeight;
        if ((lines.size() + linesPerPage - 1) / linesPerPage > MAX_XML_PDF_PAGES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "L'XML è troppo esteso per generare il PDF di verifica (massimo 500 pagine)");
        }
        try (PDDocument pdf = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (int start = 0; start < lines.size(); start += linesPerPage) {
                BufferedImage pageImage = new BufferedImage(imageWidth, imageHeight, BufferedImage.TYPE_BYTE_BINARY);
                Graphics2D graphics = pageImage.createGraphics();
                graphics.setColor(Color.WHITE);
                graphics.fillRect(0, 0, imageWidth, imageHeight);
                graphics.setColor(Color.BLACK);
                graphics.setFont(font);
                graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                int y = margin * scale + font.getSize();
                int end = Math.min(start + linesPerPage, lines.size());
                for (int index = start; index < end; index++) {
                    graphics.drawString(lines.get(index), margin * scale, y);
                    y += lineHeight * scale;
                }
                graphics.dispose();

                PDPage page = new PDPage(PDRectangle.A4);
                pdf.addPage(page);
                var image = LosslessFactory.createFromImage(pdf, pageImage);
                try (var content = new org.apache.pdfbox.pdmodel.PDPageContentStream(pdf, page)) {
                    content.drawImage(image, 0, 0, pageWidth, pageHeight);
                }
                pageImage.flush();
            }
            pdf.getDocumentInformation().setTitle("Copia di consultazione XML FatturaPA");
            pdf.getDocumentInformation().setSubject("Resa grafica del contenuto XML originale; nessun dato estratto o modificato");
            pdf.save(output);
            return output.toByteArray();
        }
    }

    private String decodificaXml(byte[] bytes) {
        String declaration = new String(bytes, 0, Math.min(bytes.length, 256), StandardCharsets.ISO_8859_1);
        Matcher encoding = Pattern.compile("(?i)encoding\\s*=\\s*['\\\"]([^'\\\"]+)['\\\"]").matcher(declaration);
        if (encoding.find()) {
            try {
                return new String(bytes, Charset.forName(encoding.group(1)));
            } catch (RuntimeException ignored) {
                // In caso di dichiarazione non riconosciuta si usa UTF-8 come fallback.
            }
        }
        return new String(bytes, StandardCharsets.UTF_8);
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
        Element address = first(subject, "Sede");
        put(result, "indirizzo", value(address, "Indirizzo"));
        put(result, "numeroCivico", value(address, "NumeroCivico"));
        put(result, "cap", value(address, "CAP"));
        put(result, "comune", value(address, "Comune"));
        put(result, "provincia", value(address, "Provincia"));
        put(result, "nazione", value(address, "Nazione"));
        return result;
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
            Object value = hasElement ? mappaElemento(child, profondita + 1) : child.getTextContent().trim();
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
