package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.CompilazioneManualeBozzaRequest;
import com.example.gestionale_auto.amministrazione.dto.CompilazioneManualeConfermaRequest;
import com.example.gestionale_auto.amministrazione.dto.CompilazioneManualeResponse;
import com.example.gestionale_auto.amministrazione.model.AllegatoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.repository.AllegatoAmministrativoRepository;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

@Service
@RequiredArgsConstructor
public class CompilazioneManualeAttiService {
    private static final long MAX_BYTES = 15L * 1024 * 1024;
    private static final Pattern TARGA = Pattern.compile("^[A-Z]{2}[0-9]{3}[A-Z]{2}$");
    private static final Pattern PRATICA = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9 ./_-]{0,39}$");
    private static final Set<String> CAMPI = Set.of("targa", "dataAtto", "prezzo", "regimeIvaAtto",
        "riferimentoPratica", "qualitaVenditore", "denominazioneVenditore", "importiVersati",
        "denominazioneAcquirente", "note", "pagamento", "acconti", "permuta", "provenienza");
    private static final Set<String> CAMPI_DOCUMENTATI = Set.of("denominazioneVenditore", "importiVersati",
        "note", "pagamento", "acconti", "permuta", "provenienza");
    private static final Set<String> ORIGINI = Set.of("MANUALE", "OCR_CONFERMATO", "NON_DOCUMENTATO");

    private final ImportazioneDocumentaleRepository importazioni;
    private final DocumentoAmministrativoRepository documenti;
    private final AllegatoAmministrativoRepository allegati;
    private final AutoRepository auto;
    private final StorageDocumentiService storage;
    private final ObjectMapper mapper;

    public record OriginalePdf(byte[] contenuto, String nomeOriginale, String tipoContenuto) {}

    @Transactional
    public CompilazioneManualeResponse acquisisci(MultipartFile file) throws IOException {
        validaPdf(file);
        byte[] bytes = file.getBytes();
        String hash = sha256(bytes);
        List<ImportazioneDocumentale> duplicati = importazioni.findAllBySha256(hash);
        if (!duplicati.isEmpty()) {
            ImportazioneDocumentale esistente = duplicati.stream()
                .max(java.util.Comparator.comparing(ImportazioneDocumentale::getCreatoIl)).orElseThrow();
            if (esistente.getStato() == ImportazioneDocumentale.Stato.DA_REVISIONARE)
                inizializzaBozzaManualeSeAssente(esistente);
            return risposta(esistente, true);
        }

        String path = storage.salva(file);
        try {
            ImportazioneDocumentale elemento = new ImportazioneDocumentale();
            elemento.setNomeOriginale(nomeSicuro(file.getOriginalFilename()));
            elemento.setTipoContenuto("application/pdf");
            elemento.setDimensioneBytes(bytes.length);
            elemento.setSha256(hash);
            elemento.setPercorsoStorage(path);
            elemento.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
            ObjectNode root = mapper.createObjectNode();
            root.put("versioneSchemaAnteprima", 1);
            root.put("formato", "PDF_ATTO_ACQUISTO_MANUALE");
            root.put("metodoEstrazione", "MANUALE_NON_ESEGUITO");
            root.put("tipoSuggerito", "ATTO_ACQUISTO");
            root.putObject("campiDocumento");
            root.putObject("cedentePrestatore");
            root.putObject("cessionarioCommittente");
            root.putArray("righe");
            root.putArray("riepiloghiIva");
            root.putArray("pagamenti");
            root.putObject("veicolo");
            root.putNull("testoEstratto");
            root.putArray("avvisi").add("OCR non eseguito: compilazione manuale assistita.");
            ObjectNode draft = root.putObject("compilazioneManuale");
            draft.put("versione", 1);
            draft.put("stato", "BOZZA");
            draft.put("creataIl", Instant.now().toString());
            draft.put("creataDa", utenteCorrente());
            draft.putObject("campi");
            elemento.setAnteprimaJson(mapper.writeValueAsString(root));
            return risposta(importazioni.saveAndFlush(elemento), false);
        } catch (RuntimeException | IOException failure) {
            storage.elimina(path);
            throw failure;
        }
    }


    @Transactional
    public CompilazioneManualeResponse creaBozzaSenzaPdf() {
        ImportazioneDocumentale elemento = new ImportazioneDocumentale();
        elemento.setNomeOriginale("Atto manuale senza allegato");
        elemento.setTipoContenuto("application/x-vecto-manual");
        elemento.setDimensioneBytes(0);
        elemento.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
        ObjectNode root = mapper.createObjectNode();
        root.put("versioneSchemaAnteprima", 1);
        root.put("formato", "ATTO_ACQUISTO_MANUALE");
        root.put("metodoEstrazione", "MANUALE_NON_ESEGUITO");
        root.put("tipoSuggerito", "ATTO_ACQUISTO");
        root.putObject("campiDocumento");
        root.putObject("cedentePrestatore");
        root.putObject("cessionarioCommittente");
        root.putArray("righe");
        root.putArray("riepiloghiIva");
        root.putArray("pagamenti");
        root.putObject("veicolo");
        root.putNull("testoEstratto");
        root.putArray("avvisi");
        ObjectNode draft = root.putObject("compilazioneManuale");
        draft.put("versione", 1);
        draft.put("stato", "BOZZA");
        draft.put("creataIl", Instant.now().toString());
        draft.put("creataDa", utenteCorrente());
        draft.putObject("campi");
        elemento.setAnteprimaJson(serializza(root));
        return risposta(importazioni.saveAndFlush(elemento), false);
    }

    @Transactional
    public CompilazioneManualeResponse allegaPdf(Long id, MultipartFile file) throws IOException {
        validaPdf(file);
        ImportazioneDocumentale elemento = importazioni.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Bozza atto non trovata."));
        verificaRevisionabile(elemento);
        if (elemento.getPercorsoStorage() != null && !elemento.getPercorsoStorage().isBlank())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Un PDF è già allegato a questa bozza.");
        byte[] bytes = file.getBytes();
        String path = storage.salva(file);
        try {
            elemento.setNomeOriginale(nomeSicuro(file.getOriginalFilename()));
            elemento.setTipoContenuto("application/pdf");
            elemento.setDimensioneBytes(bytes.length);
            elemento.setSha256(sha256(bytes));
            elemento.setPercorsoStorage(path);
            ObjectNode root = leggiRoot(elemento.getAnteprimaJson());
            root.put("formato", "PDF_ATTO_ACQUISTO_MANUALE");
            root.put("metodoEstrazione", "MANUALE_NON_ESEGUITO");
            elemento.setAnteprimaJson(serializza(root));
            return risposta(importazioni.saveAndFlush(elemento), false);
        } catch (RuntimeException failure) {
            storage.elimina(path);
            throw failure;
        }
    }

    @Transactional(readOnly = true)
    public OriginalePdf originale(Long id) throws IOException {
        ImportazioneDocumentale elemento = carica(id);
        String contentType = elemento.getTipoContenuto() == null ? "" : elemento.getTipoContenuto().toLowerCase(Locale.ROOT);
        boolean supported = Set.of("application/pdf", "application/xml", "text/xml", "application/octet-stream").contains(contentType)
            && (elemento.getNomeOriginale().toLowerCase(Locale.ROOT).endsWith(".pdf")
                || elemento.getNomeOriginale().toLowerCase(Locale.ROOT).endsWith(".xml"));
        if (elemento.getStato() != ImportazioneDocumentale.Stato.DA_REVISIONARE
                || elemento.getPercorsoStorage() == null || elemento.getPercorsoStorage().isBlank() || !supported) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Originale PDF/XML disponibile soltanto per un'importazione in revisione.");
        }
        String safeType = elemento.getNomeOriginale().toLowerCase(Locale.ROOT).endsWith(".pdf")
            ? "application/pdf" : "application/xml";
        return new OriginalePdf(storage.leggi(elemento.getPercorsoStorage()),
            nomeSicuro(elemento.getNomeOriginale()), safeType);
    }

    @Transactional(readOnly = true)
    public CompilazioneManualeResponse leggiBozza(Long id) {
        ImportazioneDocumentale elemento = carica(id);
        ObjectNode root = leggiRoot(elemento.getAnteprimaJson());
        if (!root.has("compilazioneManuale"))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Compilazione manuale non inizializzata per questa importazione.");
        return risposta(elemento, false);
    }

    @Transactional
    public CompilazioneManualeResponse salvaBozza(Long id, CompilazioneManualeBozzaRequest request) {
        if (request == null || request.versioneAttesa() == null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Versione attesa obbligatoria.");
        ImportazioneDocumentale elemento = importazioni.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Importazione non trovata."));
        verificaRevisionabile(elemento);
        ObjectNode root = leggiRoot(elemento.getAnteprimaJson());
        ObjectNode draft = draft(root);
        long versione = draft.path("versione").asLong(0);
        if (request.versioneAttesa() != versione)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bozza modificata da un altro operatore: ricaricare la versione corrente.");

        Map<String, Object> values = request.campi() == null ? Map.of() : request.campi();
        Map<String, String> origins = request.origini() == null ? Map.of() : request.origini();
        Map<String, String> evidence = request.evidenze() == null ? Map.of() : request.evidenze();
        for (String key : values.keySet()) if (!CAMPI.contains(key))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Campo non ammesso nella compilazione manuale: " + key);
        for (String key : origins.keySet()) if (!CAMPI.contains(key))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Origine non ammessa per il campo: " + key);
        for (String key : origins.keySet()) if (!values.containsKey(key))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'origine deve accompagnare il valore del campo: " + key);
        for (String key : evidence.keySet()) if (!CAMPI.contains(key) || !values.containsKey(key))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'evidenza deve riferirsi a un campo compilato: " + key);

        ObjectNode fields = (ObjectNode) draft.path("campi");
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            String key = entry.getKey();
            String origin = origins.getOrDefault(key, entry.getValue() == null ? "NON_DOCUMENTATO" : "MANUALE");
            if (!ORIGINI.contains(origin))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Origine campo non valida: " + key);
            if ("OCR_CONFERMATO".equals(origin) && !candidatoOcrPresente(root, key, entry.getValue()))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il valore non corrisponde a un candidato OCR documentato: " + key);
            if ("NON_DOCUMENTATO".equals(origin) && entry.getValue() != null)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Un campo NON_DOCUMENTATO deve avere valore nullo: " + key);
            Object normalized = normalizzaCampo(key, entry.getValue());
            ObjectNode field = mapper.createObjectNode();
            field.set("valore", mapper.valueToTree(normalized));
            field.put("origine", origin);
            if (evidence.get(key) != null && !evidence.get(key).isBlank())
                field.put("evidenza", limita(evidence.get(key), 500));
            else field.putNull("evidenza");
            fields.set(key, field);
        }
        draft.put("versione", versione + 1);
        draft.put("stato", "BOZZA");
        draft.put("modificataIl", Instant.now().toString());
        draft.put("modificataDa", utenteCorrente());
        elemento.setAnteprimaJson(serializza(root));
        importazioni.save(elemento);
        return risposta(elemento, false);
    }

    @Transactional
    public CompilazioneManualeResponse conferma(Long id, CompilazioneManualeConfermaRequest request) {
        if (request == null || request.versioneAttesa() == null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Versione attesa obbligatoria.");
        ImportazioneDocumentale elemento = importazioni.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Importazione non trovata."));
        if (elemento.getStato() == ImportazioneDocumentale.Stato.REGISTRATA && elemento.getDocumentoId() != null)
            return risposta(elemento, true);
        verificaRevisionabile(elemento);
        ObjectNode root = leggiRoot(elemento.getAnteprimaJson());
        ObjectNode draft = draft(root);
        long versione = draft.path("versione").asLong(0);
        if (request.versioneAttesa() != versione)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bozza modificata: ricaricare prima di confermare.");
        ObjectNode fields = (ObjectNode) draft.path("campi");
        String targa = testo(valore(fields, "targa"));
        LocalDate dataAtto = data(valore(fields, "dataAtto"));
        BigDecimal prezzo = decimale(valore(fields, "prezzo"));
        String regime = testo(valore(fields, "regimeIvaAtto"));
        String pratica = testo(valore(fields, "riferimentoPratica"));
        String qualita = testo(valore(fields, "qualitaVenditore"));
        if (targa == null || !TARGA.matcher(targa.toUpperCase(Locale.ROOT)).matches())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Targa obbligatoria o non valida.");
        if (dataAtto == null || dataAtto.isAfter(LocalDate.now().plusDays(1)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Data atto obbligatoria o non valida.");
        if (prezzo == null || prezzo.signum() <= 0 || prezzo.compareTo(new BigDecimal("1000000")) > 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Prezzo obbligatorio e compreso tra 0,01 e 1.000.000 euro.");
        if (regime == null || !Set.of("MARGINE_GLOBALE", "ORDINARIO", "DA_VERIFICARE").contains(regime))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Regime IVA atto non valido.");
        if (pratica == null || !PRATICA.matcher(pratica).matches())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Riferimento pratica obbligatorio o non valido.");
        if (qualita == null || !Set.of("PRIVATO", "IMPRESA", "COMMERCIANTE", "ALTRO").contains(qualita))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Qualità venditore obbligatoria o non valida.");
        String venditore = testo(valore(fields, "denominazioneVenditore"));
        String acquirente = testo(valore(fields, "denominazioneAcquirente"));
        if (venditore == null || venditore.isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Denominazione venditore obbligatoria.");
        if (acquirente == null || acquirente.isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Denominazione acquirente obbligatoria.");

        List<String> warnings = avvisiDuplicato(targa.toUpperCase(Locale.ROOT), pratica);
        boolean possibleDuplicate = !warnings.isEmpty();
        Map<String, Object> quadratura = quadratura(valore(fields, "importiVersati"));
        if ("NON_COERENTE".equals(quadratura.get("stato")))
            warnings.add("Gli importi versati non quadrano: verificare i valori e il totale riportato nell'atto.");

        Auto veicolo = auto.findByTargaIgnoreCase(targa.toUpperCase(Locale.ROOT)).orElse(null);
        ObjectNode finalSnapshot = mapper.createObjectNode();
        finalSnapshot.put("versione", 1);
        finalSnapshot.put("tipoDocumento", "ATTO_ACQUISTO");
        finalSnapshot.put("utente", utenteCorrente());
        finalSnapshot.put("confermatoIl", Instant.now().toString());
        ObjectNode propostaOcr = finalSnapshot.putObject("propostaOcr");
        propostaOcr.set("campiDocumento", root.path("campiDocumento").deepCopy());
        propostaOcr.set("veicolo", root.path("veicolo").deepCopy());
        propostaOcr.set("avvisi", root.path("avvisi").deepCopy());
        finalSnapshot.set("candidatiOcr", root.path("campiDocumento").path("campiConEvidenza").deepCopy());
        ObjectNode campiFinali = fields.deepCopy();
        for (String key : CAMPI) {
            if (!campiFinali.has(key)) {
                ObjectNode notDocumented = campiFinali.putObject(key);
                notDocumented.putNull("valore");
                notDocumented.put("origine", "NON_DOCUMENTATO");
                notDocumented.putNull("evidenza");
            }
        }
        finalSnapshot.set("campiFinali", campiFinali);
        finalSnapshot.put("classificazioneFiscale", "DA_VERIFICARE");
        finalSnapshot.put("ammissioneAutomaticaMargine", false);
        finalSnapshot.set("quadraturaImportiVersati", mapper.valueToTree(quadratura));
        finalSnapshot.set("avvisi", mapper.valueToTree(warnings));
        finalSnapshot.put("duplicato", possibleDuplicate);
        if (veicolo != null) {
            ObjectNode match = finalSnapshot.putObject("veicoloInventario");
            match.put("autoId", veicolo.getId());
            match.put("targa", veicolo.getTarga());
            match.put("origine", "INVENTARIO");
        }

        root.set("confermaManuale", finalSnapshot);
        draft.put("stato", "CONFERMATA");
        draft.put("confermataIl", finalSnapshot.path("confermatoIl").asText());
        draft.put("confermataDa", utenteCorrente());

        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setTipo(DocumentoAmministrativo.Tipo.ATTO_ACQUISTO);
        documento.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
        documento.setNumeroDocumento(pratica.length() > 80 ? pratica.substring(0, 80) : pratica);
        documento.setDataDocumento(dataAtto);
        documento.setTotale(prezzo);
        documento.setValuta("EUR");
        documento.setVeicolo(veicolo);
        documento.setDescrizione("Atto di acquisto veicolo da " + venditore + " a " + acquirente
            + ". Compilazione manuale; classificazione fiscale DA_VERIFICARE.");
        documento.setDatiEstratti(serializza(root));
        documento = documenti.saveAndFlush(documento);

        if (elemento.getPercorsoStorage() != null && !elemento.getPercorsoStorage().isBlank()) {
            AllegatoAmministrativo allegato = new AllegatoAmministrativo();
            allegato.setDocumento(documento);
            allegato.setNomeOriginale(elemento.getNomeOriginale());
            allegato.setPercorsoStorage(elemento.getPercorsoStorage());
            allegato.setTipoContenuto("application/pdf");
            allegato.setDimensioneBytes(elemento.getDimensioneBytes());
            allegato.setSha256(elemento.getSha256());
            allegati.save(allegato);
        }

        elemento.setDocumentoId(documento.getId());
        elemento.setPercorsoStorage(null);
        elemento.setStato(ImportazioneDocumentale.Stato.REGISTRATA);
        elemento.setAnteprimaJson(serializza(root));
        importazioni.save(elemento);
        return risposta(elemento, false);
    }

    private List<String> avvisiDuplicato(String targa, String pratica) {
        List<String> warnings = new ArrayList<>();
        for (DocumentoAmministrativo doc : documenti.findAllByDatiEstrattiContaining(targa)) {
            try {
                JsonNode root = mapper.readTree(doc.getDatiEstratti());
                JsonNode fields = root.path("confermaManuale").path("campiFinali");
                if (targa.equalsIgnoreCase(testo(valore(fields, "targa")))) {
                    warnings.add("Esiste già un atto/documento con la stessa targa (documento " + doc.getId() + "). Verificare che non sia un duplicato.");
                    break;
                }
            } catch (Exception ignored) { }
        }
        for (DocumentoAmministrativo doc : documenti.findAllByDatiEstrattiContaining(pratica)) {
            try {
                JsonNode root = mapper.readTree(doc.getDatiEstratti());
                JsonNode fields = root.path("confermaManuale").path("campiFinali");
                if (pratica.equalsIgnoreCase(testo(valore(fields, "riferimentoPratica")))) {
                    warnings.add("Esiste già un atto/documento con lo stesso riferimento pratica (documento " + doc.getId() + "). Verificare che non sia un duplicato.");
                    break;
                }
            } catch (Exception ignored) { }
        }
        return warnings;
    }

    private Map<String, Object> quadratura(JsonNode node) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (node == null || !node.isObject() || node.isEmpty()) {
            result.put("stato", "NON_DOCUMENTATA");
            result.put("totaleComponenti", null);
            result.put("totaleDichiarato", null);
            return result;
        }
        BigDecimal total = decimal(node.get("totale"));
        BigDecimal components = BigDecimal.ZERO;
        int count = 0;
        var fields = node.fields();
        while (fields.hasNext()) {
            var field = fields.next();
            if ("totale".equals(field.getKey())) continue;
            BigDecimal amount = decimal(field.getValue());
            if (amount != null) { components = components.add(amount); count++; }
        }
        BigDecimal difference = total == null || count == 0 ? null : total.subtract(components).abs();
        String status = difference == null ? "NON_VERIFICABILE"
            : difference.compareTo(new BigDecimal("0.01")) <= 0 ? "COERENTE" : "NON_COERENTE";
        result.put("stato", status);
        result.put("totaleComponenti", count == 0 ? null : components);
        result.put("totaleDichiarato", total);
        result.put("scostamento", difference);
        return result;
    }

    private Object normalizzaCampo(String key, Object raw) {
        if (raw == null) return null;
        if ("importiVersati".equals(key)) {
            JsonNode node = mapper.valueToTree(raw);
            if (!node.isObject()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "importiVersati deve essere un oggetto con importi documentati.");
            return node;
        }
        if (Set.of("targa", "dataAtto", "prezzo", "regimeIvaAtto", "riferimentoPratica", "qualitaVenditore",
                "denominazioneVenditore", "denominazioneAcquirente", "note", "pagamento", "acconti", "permuta", "provenienza").contains(key)) {
            String value = raw.toString().trim();
            if (value.isBlank()) return null;
            if ("targa".equals(key) || "regimeIvaAtto".equals(key) || "qualitaVenditore".equals(key))
                return value.toUpperCase(Locale.ROOT);
            if ("dataAtto".equals(key)) {
                try { return LocalDate.parse(value).toString(); }
                catch (Exception e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "dataAtto deve essere in formato YYYY-MM-DD."); }
            }
            if ("prezzo".equals(key)) {
                try {
                    BigDecimal amount = new BigDecimal(value.replace(",", ".")).setScale(2, java.math.RoundingMode.UNNECESSARY);
                    if (amount.signum() < 0) throw new NumberFormatException();
                    return amount.toPlainString();
                } catch (Exception e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "prezzo deve essere un importo EUR con massimo due decimali."); }
            }
            int max = "note".equals(key) ? 2000
                : ("denominazioneVenditore".equals(key) || "denominazioneAcquirente".equals(key)) ? 160 : 500;
            if (value.length() > max) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Campo troppo lungo: " + key);
            return value;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Campo non supportato.");
    }

    private boolean candidatoOcrPresente(JsonNode root, String field, Object value) {
        if (value == null) return false;
        String expected = value.toString();
        JsonNode evidence = root.path("campiDocumento").path("campiConEvidenza").path(field);
        JsonNode candidates = evidence.path("candidati");
        if (candidates.isArray()) {
            for (JsonNode candidate : candidates) {
                if (expected.equalsIgnoreCase(candidate.path("valore").asText())) return true;
            }
        }
        Set<String> names = switch (field) {
            case "targa" -> Set.of("targa", "plate");
            case "dataAtto" -> Set.of("dataAtto", "data");
            case "prezzo" -> Set.of("prezzo", "corrispettivo", "importo");
            case "riferimentoPratica" -> Set.of("riferimentoPratica", "numeroPratica", "pratica");
            case "qualitaVenditore" -> Set.of("qualitaVenditore", "tipoVenditore");
            case "denominazioneVenditore" -> Set.of("denominazioneVenditore", "denominazione");
            default -> Set.of(field);
        };
        return cercaValore(root, names, value.toString());
    }

    private boolean cercaValore(JsonNode node, Set<String> names, String expected) {
        if (node == null) return false;
        if (node.isObject()) {
            var fields = node.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                if (names.contains(field.getKey()) && expected.equalsIgnoreCase(field.getValue().asText())) return true;
                if (cercaValore(field.getValue(), names, expected)) return true;
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) if (cercaValore(child, names, expected)) return true;
        }
        return false;
    }

    private void inizializzaBozzaManualeSeAssente(ImportazioneDocumentale elemento) {
        try {
            ObjectNode root = leggiRoot(elemento.getAnteprimaJson());
            if (root.has("compilazioneManuale")) return;
            root.put("versioneSchemaAnteprima", 1);
            ObjectNode draft = root.putObject("compilazioneManuale");
            draft.put("versione", 1);
            draft.put("stato", "BOZZA");
            draft.put("creataIl", Instant.now().toString());
            draft.put("creataDa", utenteCorrente());
            draft.putObject("campi");
            elemento.setAnteprimaJson(serializza(root));
            importazioni.save(elemento);
        } catch (ResponseStatusException ignored) {
            // A malformed legacy preview is not overwritten or treated as a fresh manual document.
        }
    }

    private CompilazioneManualeResponse risposta(ImportazioneDocumentale elemento, boolean duplicato) {
        try {
            JsonNode root = mapper.readTree(elemento.getAnteprimaJson());
            JsonNode draft = root.path("compilazioneManuale");
            Map<String, Object> values = new LinkedHashMap<>();
            JsonNode fields = draft.path("campi");
            fields.fields().forEachRemaining(e -> values.put(e.getKey(), mapper.convertValue(e.getValue(), Object.class)));
            JsonNode confirmation = root.path("confermaManuale");
            List<String> warnings = new ArrayList<>();
            JsonNode warningNodes = confirmation.path("avvisi");
            if (warningNodes.isArray()) warningNodes.forEach(value -> warnings.add(value.asText()));
            boolean possibleDuplicate = confirmation.path("duplicato").asBoolean(false);
            return new CompilazioneManualeResponse(elemento.getId(), draft.path("versione").asLong(1),
                elemento.getStato().name(), values, warnings, elemento.getDocumentoId(), possibleDuplicate, duplicato);
        } catch (Exception e) {
            return new CompilazioneManualeResponse(elemento.getId(), 1L, elemento.getStato().name(),
                Map.of(), List.of("Anteprima non leggibile."), elemento.getDocumentoId(), false, duplicato);
        }
    }

    private ObjectNode leggiRoot(String json) {
        try {
            JsonNode node = mapper.readTree(json);
            if (node instanceof ObjectNode object) return object;
        } catch (Exception ignored) { }
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Anteprima strutturata non disponibile.");
    }

    private ObjectNode draft(ObjectNode root) {
        JsonNode node = root.path("compilazioneManuale");
        if (node instanceof ObjectNode object) return object;
        root.put("versioneSchemaAnteprima", 1);
        ObjectNode created = root.putObject("compilazioneManuale");
        created.put("versione", 1);
        created.put("stato", "BOZZA");
        created.put("creataIl", Instant.now().toString());
        created.put("creataDa", utenteCorrente());
        created.putObject("campi");
        return created;
    }

    private JsonNode valore(JsonNode fields, String key) { return fields.path(key).path("valore"); }
    private String testo(JsonNode node) { return node == null || node.isMissingNode() || node.isNull() ? null : node.asText(null); }
    private LocalDate data(JsonNode node) {
        try { String value = testo(node); return value == null ? null : LocalDate.parse(value); }
        catch (Exception e) { return null; }
    }
    private BigDecimal decimale(JsonNode node) { return decimal(node); }
    private BigDecimal decimal(JsonNode node) {
        try { return node == null || node.isNull() ? null : new BigDecimal(node.asText().trim().replace(",", ".")); }
        catch (Exception e) { return null; }
    }

    private void verificaRevisionabile(ImportazioneDocumentale elemento) {
        if (elemento.getStato() != ImportazioneDocumentale.Stato.DA_REVISIONARE)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bozza modificabile/confermabile soltanto mentre l'importazione è in revisione.");
        boolean manualeSenzaFile = "application/x-vecto-manual".equals(elemento.getTipoContenuto())
            && (elemento.getPercorsoStorage() == null || elemento.getPercorsoStorage().isBlank());
        if (!manualeSenzaFile && (elemento.getPercorsoStorage() == null || elemento.getPercorsoStorage().isBlank()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Originale non disponibile.");
    }

    private ImportazioneDocumentale carica(Long id) {
        return importazioni.findById(id).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Importazione non trovata."));
    }

    private void validaPdf(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selezionare un PDF non vuoto.");
        if (file.getSize() > MAX_BYTES) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Il PDF non può superare 15 MB.");
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (!name.endsWith(".pdf") || !"application/pdf".equalsIgnoreCase(file.getContentType()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "È richiesto un file PDF con content type application/pdf.");
        byte[] prefix = new byte[5];
        try (var input = file.getInputStream()) {
            int read = input.read(prefix);
            if (read < 5 || prefix[0] != '%' || prefix[1] != 'P' || prefix[2] != 'D' || prefix[3] != 'F' || prefix[4] != '-')
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il contenuto caricato non è un PDF valido.");
        }
    }

    private String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (Exception e) { throw new IllegalStateException("SHA-256 non disponibile.", e); }
    }

    private String serializza(ObjectNode root) {
        try { return mapper.writeValueAsString(root); }
        catch (Exception e) { throw new IllegalStateException("Impossibile serializzare la bozza manuale.", e); }
    }

    private String utenteCorrente() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String name = authentication == null ? null : authentication.getName();
        return name == null || name.isBlank() ? "utente-non-identificato" : name.substring(0, Math.min(150, name.length()));
    }

    private String nomeSicuro(String name) {
        String safe = name == null || name.isBlank() ? "atto-acquisto.pdf" : name.replaceAll("[\\\\/\\p{Cntrl}]", "_");
        return safe.length() > 255 ? safe.substring(safe.length() - 255) : safe;
    }

    private String limita(String value, int max) { return value.length() > max ? value.substring(0, max) : value; }
}
