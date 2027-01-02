package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.VectoBuildInfo;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.simulazione.MargineGlobaleSimulator;
import com.example.gestionale_auto.repository.AutoRepository;
import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest;
import com.example.gestionale_auto.iva.dto.RevisioneIvaMassivaRequest;
import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest.RigaRevisioneIvaRequest;
import com.example.gestionale_auto.iva.model.StatoLiquidazionePeriodicaIva;
import com.example.gestionale_auto.iva.model.ConfigurazioneIva;
import com.example.gestionale_auto.iva.model.MetodoMargine;
import com.example.gestionale_auto.iva.model.StatoConfigurazioneIva;
import com.example.gestionale_auto.iva.model.StatoLiquidazioneMargineGlobale;
import com.example.gestionale_auto.iva.repository.LiquidazionePeriodicaIvaRepository;
import com.example.gestionale_auto.iva.repository.LiquidazioneMargineGlobaleRepository;
import com.example.gestionale_auto.iva.repository.ConfigurazioneIvaRepository;
import com.example.gestionale_auto.iva.repository.RegolaClassificazioneIvaRepository;
import com.example.gestionale_auto.iva.model.RegolaClassificazioneIva;
import com.example.gestionale_auto.iva.model.EsempioApprendimentoIva;
import org.springframework.beans.factory.annotation.Autowired;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

@Service
@RequiredArgsConstructor
public class RevisioneIvaService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final BigDecimal TOLLERANZA = new BigDecimal("0.02");
    private static final Set<String> CLASSIFICAZIONI = Set.of("DA_VERIFICARE", "VENDITA_ORDINARIA", "SPESA_DETRAIBILE",
        "SPESA_INDETRAIBILE", "SPESA_PARZIALE", "ACQUISTO_VEICOLO_MARGINE", "VENDITA_VEICOLO_MARGINE",
        "SPESA_RIPARAZIONE_MARGINE", "SPESA_ACCESSORIA_MARGINE", "NOTA_CREDITO_ACQUISTO_MARGINE",
        "NOTA_CREDITO_VENDITA_MARGINE", "NOTA_DEBITO_ACQUISTO_MARGINE", "NOTA_DEBITO_VENDITA_MARGINE",
        "ESENTE", "NON_IMPONIBILE", "FUORI_CAMPO", "REVERSE_CHARGE", "ALTRO");
    private static final Set<String> TRATTAMENTI = Set.of(
        "DA_VERIFICARE", "ORDINARIO", "ESENTE", "NON_IMPONIBILE", "FUORI_CAMPO",
        "REGIME_MARGINE", "REVERSE_CHARGE", "ALTRO"
    );

    private final DocumentoAmministrativoRepository documenti;
    private final LiquidazionePeriodicaIvaRepository liquidazioni;
    private final LiquidazioneMargineGlobaleRepository liquidazioniMargine;
    private final ObjectMapper mapper;
    private final MargineGlobaleSimulator simulatoreMargine;
    private final AutoRepository autoRepository;
    private final ConfigurazioneIvaRepository configurazioniIva;

    @Autowired(required = false)
    private RegolaClassificazioneIvaRepository regoleIva;

    @Autowired(required = false)
    private ApprendimentoSupervisionatoIva apprendimentoSupervisionato;

    private boolean metodoMargineGlobaleConfermato(LocalDate dataDocumento) {
        return metodoMargineGlobaleConfermato(dataDocumento, configurazioniIva.findById(1L).orElse(null));
    }

    private boolean metodoMargineGlobaleConfermato(LocalDate dataDocumento, ConfigurazioneIva config) {
        return config != null &&
            config.getStato() == StatoConfigurazioneIva.CONFERMATA
                && config.getMetodoMargine() == MetodoMargine.GLOBALE
                && (config.getRegimeFiscale() == ConfigurazioneIva.RegimeFiscale.MARGINE
                    || config.getRegimeFiscale() == ConfigurazioneIva.RegimeFiscale.MISTO)
                && config.getValidaDal() != null
                && dataDocumento != null && !dataDocumento.isBefore(config.getValidaDal());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> elenco(LocalDate dal, LocalDate al) {
        validaPeriodo(dal, al);
        List<Map<String, Object>> items = new ArrayList<>();
        List<AnteprimaEconomicaDelegata.Riga> righeEconomiche = new ArrayList<>();
        List<com.example.gestionale_auto.model.Auto> autos = autoRepository.findAll();
        Set<Long> autoIds = autos.stream().map(com.example.gestionale_auto.model.Auto::getId)
            .filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        ConfigurazioneIva configurazione = configurazioniIva.findById(1L).orElse(null);
        List<RegolaClassificazioneIva> regoleAttive = caricaRegoleAttive();
        List<EsempioApprendimentoIva> esempiApprendimento = apprendimentoSupervisionato == null
            ? List.of() : apprendimentoSupervisionato.esempiRecenti();
        List<DocumentoAmministrativo> documentiPeriodo = new ArrayList<>();
        Pageable pageRequest = PageRequest.of(0, 50);
        Page<DocumentoAmministrativo> page;
        do {
            page = documenti.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(dal, al, pageRequest);
            documentiPeriodo.addAll(page.getContent());
            if (page.hasNext()) pageRequest = page.nextPageable();
        } while (page.hasNext());
        // I documenti senza snapshot non devono sparire dai conteggi: sono visibili come NON_RIANALIZZABILE.
        List<DocumentoAmministrativo> senzaSnapshot = documenti
            .findAllByDataDocumentoBetweenAndStatoNotAndDatiEstrattiIsNullOrderByDataDocumentoAscIdAsc(
                dal, al, DocumentoAmministrativo.Stato.ARCHIVIATO);
        if (senzaSnapshot != null) documentiPeriodo.addAll(senzaSnapshot);
        documentiPeriodo.sort(Comparator.comparing(DocumentoAmministrativo::getDataDocumento)
            .thenComparing(DocumentoAmministrativo::getId));
        for (DocumentoAmministrativo documento : documentiPeriodo) {
            if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO || !documentoFiscale(documento.getTipo())) continue;
            items.add(anteprimaDocumento(documento, autos, autoIds, regoleAttive, configurazione, esempiApprendimento));
            righeEconomiche.addAll(righeAnteprimaEconomica(documento, regoleAttive));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("dal", dal);
        result.put("al", al);
        result.put("documenti", items);
        result.put("anteprimaEconomicaDelegata", AnteprimaEconomicaDelegata.genera(righeEconomiche));
        result.put("totaleDocumenti", items.size());
        result.put("documentiElaborati", items.size());
        result.put("documentiSenzaSnapshot", documentiPeriodo.stream().filter(d -> d.getDatiEstratti() == null || d.getDatiEstratti().isBlank()).count());
        result.put("statoElaborazione", "COMPLETATA");
        result.put("erroreTecnico", false);
        result.put("confermatiStaging", items.stream().filter(x -> "CONFERMATA_STAGING".equals(x.get("statoRevisione"))).count());
        result.put("daConfermare", items.stream().filter(x -> !"CONFERMATA_STAGING".equals(x.get("statoRevisione"))).count());
        result.put("documentiAnalizzati", items.size());
        long coerenti = items.stream().filter(x -> "COERENTE".equals(x.get("statoQuadratura"))).count();
        long nonCoerenti = items.stream().filter(x -> "NON_COHERENTE".equals(x.get("statoQuadratura"))).count();
        long stale = items.stream().filter(x -> "STALE".equals(x.get("statoQuadratura"))).count();
        long nonRianalizzabili = items.stream().filter(x -> "NON_RIANALIZZABILE".equals(x.get("statoQuadratura"))).count();
        // Le righe di dettaglio e i riepiloghi IVA non hanno cardinalità 1:1.
        // Differenze di quadratura, avvisi analitici e snapshot obsoleti sono metriche distinte.
        long avvisiAnalitici = items.stream().filter(x -> Boolean.TRUE.equals(x.get("avvisiAnaliticiPresenti"))).count();
        boolean conteggiQuadraturaCoerenti = items.size() == coerenti + nonCoerenti + stale + nonRianalizzabili;
        long documentiCoerenti = coerenti;
        long documentiDaRianalizzare = stale + nonRianalizzabili;
        result.put("documentiElaborati", items.size());
        result.put("documentiCoerenti", documentiCoerenti);
        result.put("documentiConAnomalie", nonCoerenti);
        result.put("differenzeReali", nonCoerenti);
        result.put("documentiConAvvisiAnalitici", avvisiAnalitici);
        result.put("snapshotObsoleti", stale);
        result.put("nonRianalizzabili", nonRianalizzabili);
        result.put("documentiDaRianalizzare", documentiDaRianalizzare);
        result.put("conteggiQuadraturaCoerenti", conteggiQuadraturaCoerenti);
        Map<String,Object> auditQuadratura = new LinkedHashMap<>();
        auditQuadratura.put("totale", items.size());
        auditQuadratura.put("elaborati", items.size());
        auditQuadratura.put("confermati", result.get("confermatiStaging"));
        auditQuadratura.put("daConfermare", result.get("daConfermare"));
        auditQuadratura.put("coerenti", documentiCoerenti);
        auditQuadratura.put("nonCoerenti", nonCoerenti);
        auditQuadratura.put("differenzeReali", nonCoerenti);
        auditQuadratura.put("stale", stale);
        auditQuadratura.put("snapshotObsoleti", stale);
        auditQuadratura.put("nonRianalizzabili", nonRianalizzabili);
        auditQuadratura.put("documentiDaRianalizzare", documentiDaRianalizzare);
        auditQuadratura.put("documentiConAnomalie", nonCoerenti);
        auditQuadratura.put("documentiConAvvisiAnalitici", avvisiAnalitici);
        auditQuadratura.put("rumoreTecnico", null);
        auditQuadratura.put("statiQuadraturaSommabili", conteggiQuadraturaCoerenti);
        auditQuadratura.put("rianalisiCompletataNonEquivaleAQuadratura", true);
        auditQuadratura.put("notaMetriche", "Anomalie/differenzeReali contano solo quadrature non coerenti; avvisi analitici sono informativi; snapshotObsoleti e nonRianalizzabili richiedono rianalisi. Il rumore tecnico è misurato soltanto dall'endpoint di rianalisi snapshot.");
        result.put("quadraturaDocumenti", auditQuadratura);
        result.put("nota", "Revisione isolata: i dati non sono registrazioni IVA e non alimentano registri o liquidazioni persistenti.");
        return result;
    }

    /**
     * Assegna una sola categoria economica primaria al documento usando fornitore e
     * insieme delle descrizioni. L'allocazione imponibile/IVA resta invece per aliquota/Natura
     * e per riga XML: una Natura neutra non riclassifica il documento.
     */
    private List<AnteprimaEconomicaDelegata.Riga> righeAnteprimaEconomica(DocumentoAmministrativo documento, List<RegolaClassificazioneIva> regoleAttive) {
        if (documento.getDatiEstratti() == null || documento.getDatiEstratti().isBlank()) return List.of();
        ObjectNode root = snapshot(documento.getDatiEstratti());
        JsonNode riepiloghi = righeIvaDocumento(root);
        if (!riepiloghi.isArray() || riepiloghi.isEmpty()) return List.of();
        JsonNode pre = root.path("prevalidazioneMargineN5");
        JsonNode fields = root.path("campiDocumento");
        JsonNode linesNode = fields.path("datiBeniServiziCompleti").path("DettaglioLinee");
        if (linesNode.isMissingNode() || linesNode.isNull()) {
            JsonNode body = fields.path("xmlCompleto").path("FatturaElettronicaBody");
            if (body.isArray() && body.size() == 1) body = body.get(0);
            linesNode = body.path("DatiBeniServizi").path("DettaglioLinee");
        }
        List<JsonNode> detailLines = new ArrayList<>();
        if (linesNode.isArray()) linesNode.forEach(detailLines::add);
        else if (linesNode.isObject()) detailLines.add(linesNode);

        String direction = direzioneDocumento(documento, root);
        String pivaFornitore = "ACQUISTO".equals(direction) ? partitaIvaControparte(root, direction) : null;
        if ((pivaFornitore == null || pivaFornitore.isBlank()) && "ACQUISTO".equals(direction)
                && documento.getAnagrafica() != null) pivaFornitore = documento.getAnagrafica().getPartitaIva();

        StringBuilder supplier = new StringBuilder();
        if (documento.getAnagrafica() != null && documento.getAnagrafica().getDenominazione() != null)
            supplier.append(documento.getAnagrafica().getDenominazione()).append(' ');
        appendText(supplier, fields.path("cedentePrestatore").path("denominazione"));
        appendText(supplier, fields.path("fornitore").path("denominazione"));
        appendText(supplier, fields.path("xmlCompleto").path("FatturaElettronicaHeader")
            .path("CedentePrestatore").path("DatiAnagrafici").path("Anagrafica").path("Denominazione"));
        if (documento.getDescrizione() != null) supplier.append(' ').append(documento.getDescrizione());

        StringBuilder allDescriptions = new StringBuilder();
        Set<String> natures = new LinkedHashSet<>();
        for (JsonNode line : detailLines) {
            appendText(allDescriptions, line.has("descrizione") ? line.path("descrizione") : line.path("Descrizione"));
            String nature = line.has("natura") ? line.path("natura").asText("") : line.path("Natura").asText("");
            if (!nature.isBlank()) natures.add(nature);
        }
        for (JsonNode summary : riepiloghi) {
            appendText(allDescriptions, summary.path("riferimentoNormativo"));
            String nature = summary.path("natura").asText("");
            if (!nature.isBlank()) natures.add(nature);
        }
        String descriptions = allDescriptions.toString();
        ClassificazioneEconomicaPreview.EsitoDocumento esitoDocumento =
            ClassificazioneEconomicaPreview.classificaDocumento(supplier.toString(), descriptions, natures);
        String primaryCategory = ClassificazioneEconomicaPreview.categoriaDaRegole(
            regoleAttive, pivaFornitore, direction, null, descriptions);
        if (primaryCategory == null) primaryCategory = esitoDocumento.categoria();
        if (esitoDocumento.conflitto() && (primaryCategory == null || primaryCategory.isBlank()))
            primaryCategory = "CONFLITTO_CLASSIFICAZIONE";
        final String documentCategory = primaryCategory;
        final String conflictDescription = esitoDocumento.conflitto()
            ? "CONFLITTO CLASSIFICAZIONE DOCUMENTO: " + esitoDocumento.motivazione() : "";

        List<AnteprimaEconomicaDelegata.Riga> result = new ArrayList<>();
        boolean documentTotalAssigned = false;
        for (int summaryIndex = 0; summaryIndex < riepiloghi.size(); summaryIndex++) {
            JsonNode summary = riepiloghi.get(summaryIndex);
            String summaryKey = documento.getId() + ":RIEPILOGO:" + summaryIndex;
            List<JsonNode> matching = detailLines.stream().filter(line -> stessaChiaveIva(
                summary.path("aliquotaIva"), summary.path("natura"),
                line.has("aliquotaIva") ? line.path("aliquotaIva") : line.path("AliquotaIVA"),
                line.has("natura") ? line.path("natura") : line.path("Natura"))).toList();
            BigDecimal summaryTaxable = dec(summary.path("imponibile"));
            BigDecimal summaryTax = dec(summary.path("imposta"));
            if (matching.isEmpty()) {
                String description = Objects.toString(summary.path("riferimentoNormativo").asText(""), "");
                if (!conflictDescription.isBlank()) description = conflictDescription + " " + description;
                result.add(new AnteprimaEconomicaDelegata.Riga(documento.getId(), documentCategory, description, direction,
                    summary.path("natura").asText(null), summaryTaxable, summaryTax,
                    documentTotalAssigned ? null : documento.getTotale(),
                    !pre.path("veicoloId").asText("").isBlank(), pre.path("provenienzaVerificata").asBoolean(false),
                    pre.path("mancataDetrazioneDocumentata").asBoolean(false),
                    root.path("collegamentoVeicoloStockUnivoco").asBoolean(false),
                    root.path("costoSostenutoDaMc").asBoolean(false),
                    root.path("riaddebitatoComeAnticipazione").asBoolean(false),
                    root.path("voucherVerificato").asBoolean(false), pivaFornitore, summaryKey));
                documentTotalAssigned = true;
                continue;
            }
            BigDecimal totalWeight = matching.stream().map(line -> {
                    BigDecimal weight = dec(line.has("prezzoTotale") ? line.path("prezzoTotale") : line.path("PrezzoTotale"));
                    return weight == null ? BigDecimal.ONE : weight.abs();
                }).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal allocatedTaxable = BigDecimal.ZERO;
            BigDecimal allocatedTax = BigDecimal.ZERO;
            for (int i = 0; i < matching.size(); i++) {
                JsonNode line = matching.get(i);
                BigDecimal weight = dec(line.has("prezzoTotale") ? line.path("prezzoTotale") : line.path("PrezzoTotale"));
                if (weight == null) weight = BigDecimal.ONE;
                weight = weight.abs();
                BigDecimal taxablePart;
                BigDecimal taxPart;
                if (i == matching.size() - 1) {
                    taxablePart = summaryTaxable == null ? null : summaryTaxable.subtract(allocatedTaxable);
                    taxPart = summaryTax == null ? null : summaryTax.subtract(allocatedTax);
                } else {
                    BigDecimal denominator = totalWeight.signum() == 0 ? BigDecimal.valueOf(matching.size()) : totalWeight;
                    BigDecimal numerator = totalWeight.signum() == 0 ? BigDecimal.ONE : weight;
                    taxablePart = summaryTaxable == null ? null : summaryTaxable.multiply(numerator)
                        .divide(denominator, 2, RoundingMode.HALF_UP);
                    taxPart = summaryTax == null ? null : summaryTax.multiply(numerator)
                        .divide(denominator, 2, RoundingMode.HALF_UP);
                    if (taxablePart != null) allocatedTaxable = allocatedTaxable.add(taxablePart);
                    if (taxPart != null) allocatedTax = allocatedTax.add(taxPart);
                }
                String description = line.has("descrizione") ? line.path("descrizione").asText("")
                    : line.path("Descrizione").asText("");
                if (!conflictDescription.isBlank()) description = conflictDescription + " " + description;
                String nature = summary.path("natura").asText(null);
                result.add(new AnteprimaEconomicaDelegata.Riga(
                    documento.getId(), documentCategory, description, direction, nature, taxablePart, taxPart,
                    documentTotalAssigned ? null : documento.getTotale(),
                    !pre.path("veicoloId").asText("").isBlank(), pre.path("provenienzaVerificata").asBoolean(false),
                    pre.path("mancataDetrazioneDocumentata").asBoolean(false),
                    root.path("collegamentoVeicoloStockUnivoco").asBoolean(false)
                        || summary.path("collegamentoVeicoloStockUnivoco").asBoolean(false),
                    root.path("costoSostenutoDaMc").asBoolean(false),
                    root.path("riaddebitatoComeAnticipazione").asBoolean(false),
                    root.path("voucherVerificato").asBoolean(false), pivaFornitore, summaryKey));
                documentTotalAssigned = true;
            }
        }
        return result;
    }

    private void appendText(StringBuilder target, JsonNode value) {
        if (value != null && !value.isMissingNode() && !value.isNull()) {
            String text = value.isValueNode() ? value.asText("") : "";
            if (!text.isBlank()) target.append(' ').append(text);
        }
    }

    @Transactional
    public Map<String, Object> dettaglio(Long documentoId) {
        DocumentoAmministrativo documento = documenti.findByIdForUpdate(documentoId).orElseGet(() -> carica(documentoId));
        riconciliaSnapshotLegacy(documento);
        List<com.example.gestionale_auto.model.Auto> autos = autoRepository.findAll();
        Set<Long> autoIds = autos.stream().map(com.example.gestionale_auto.model.Auto::getId)
            .filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        ConfigurazioneIva configurazione = configurazioniIva.findById(1L).orElse(null);
        List<EsempioApprendimentoIva> esempiApprendimento = apprendimentoSupervisionato == null
            ? List.of() : apprendimentoSupervisionato.esempiRecenti();
        return anteprimaDocumento(documento, autos, autoIds, caricaRegoleAttive(), configurazione, esempiApprendimento);
    }

    @Transactional
    public Map<String, Object> conferma(Long documentoId, RevisioneIvaDocumentoRequest request) {
        DocumentoAmministrativo documento = documenti.findByIdForUpdate(documentoId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento non trovato."));
        if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Documento archiviato: riattivarlo con ripristino controllato prima di revisionare IVA.");
        }
        if (request != null && "VENDITA".equalsIgnoreCase(request.direzione())
                && (documento.getAnagrafica() == null
                    || !Set.of(com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa.Ruolo.CLIENTE,
                               com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa.Ruolo.ENTRAMBI)
                        .contains(documento.getAnagrafica().getRuolo()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Vendita senza controparte cliente valida: collegare un'anagrafica con ruolo CLIENTE o ENTRAMBI prima della revisione IVA.");
        }
        verificaPeriodoAperto(documento.getDataDocumento());
        riconciliaSnapshotLegacy(documento);
        ObjectNode root = snapshot(documento.getDatiEstratti());
        if (!quadraturaSnapshotOk(root)) throw new ResponseStatusException(HttpStatus.CONFLICT,
            "ANALISI_IVA_NON_VALIDA: la quadratura canonica XML non è coerente. Rianalizzare il documento e verificare DettaglioLinee, DatiRiepilogo e ImportoTotaleDocumento.");
        String tipoDocumentoXml = root.path("campiDocumento").path("tipoDocumento").asText(
            root.path("tipoDocumentoXmlManuale").asText(root.path("tipoDocumentoXml").asText(""))).toUpperCase();
        JsonNode riepiloghi = righeIvaDocumento(root);
        if (!riepiloghi.isArray() || riepiloghi.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Il documento non contiene riepiloghi IVA XML.");
        }
        if (request == null || request.direzione() == null
                || !Set.of("ACQUISTO", "VENDITA").contains(request.direzione())
                || request.righe() == null || request.righe().size() != riepiloghi.size()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Indicare direzione e una classificazione per ogni riga DatiRiepilogo.");
        }

        JsonNode previous = root.path("revisioneIva");
        if (!previous.isMissingNode() && !previous.isNull()
                && (request.motivo() == null || request.motivo().isBlank())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Per rettificare una revisione già confermata indicare il motivo della modifica.");
        }

        ArrayNode confirmedRows = mapper.createArrayNode();
        List<String> blockers = new ArrayList<>();
        int index = 0;
        for (RigaRevisioneIvaRequest row : request.righe()) {
            JsonNode original = riepiloghi.get(index);
            int expectedNumber = index + 1;
            if (row == null) {
                blockers.add("Classificazione mancante alla riga " + expectedNumber + ".");
                index++;
                continue;
            }
            String natureCode = original.path("natura").asText("");
            BigDecimal xmlRate = dec(original.path("aliquotaIva"));
            if (natureCode.toUpperCase(Locale.ROOT).startsWith("N1") && xmlRate != null && xmlRate.signum() > 0) {
                blockers.add("Riga " + expectedNumber + ": Natura N1 incompatibile con AliquotaIVA positiva; verificare il codice Natura e il riepilogo XML originale prima di qualsiasi conferma. Conferma singola e massiva bloccate.");
            }
            if (!"N5".equalsIgnoreCase(natureCode) && (request.motivo() == null || request.motivo().isBlank())) {
                blockers.add("Riga " + expectedNumber + ": per ogni aliquota o Natura diversa da N5 è obbligatorio motivare la scelta di Simone.");
            }
            if (Set.of("N1", "N2", "N3", "N4").stream().anyMatch(natureCode::startsWith)
                    && original.path("riferimentoNormativo").asText("").isBlank()) {
                blockers.add("Riga " + expectedNumber + ": per Natura " + natureCode + " indicare il riferimento normativo e la prova documentale prima della conferma.");
            }
            if ("N3.1".equalsIgnoreCase(natureCode) && "VENDITA".equals(request.direzione())) {
                blockers.add("Esportazione N3.1: il costo del veicolo deve essere escluso dal margine globale e rettificato nel periodo; flusso export dedicato non ancora disponibile.");
            }
            if ("DOGANA".equals(tipoDocumentoXml)) {
                blockers.add("Importazione extra-UE: allegare e riconciliare la bolletta doganale in un flusso dedicato prima della liquidazione.");
            }
            if ("PERMUTA".equals(tipoDocumentoXml)) {
                blockers.add("Permuta: separare le due cessioni (veicolo ricevuto e veicolo ceduto) con distinti documenti e veicoli prima di liquidare.");
            }
            if (Set.of("TD02", "TD03").contains(tipoDocumentoXml)) {
                blockers.add("Acconto/anticipo: collegare e riconciliare la fattura finale prima di liquidare per evitare doppio conteggio.");
            }
            if (Set.of("TD17", "TD18", "TD19").contains(tipoDocumentoXml)) {
                if (!"REVERSE_CHARGE".equals(row.trattamento())) {
                    blockers.add(tipoDocumentoXml + ": operazione estero/integrazione richiede trattamento reverse charge esplicito.");
                }
                if (row.classificazione() != null && row.classificazione().contains("MARGINE")) {
                    blockers.add(tipoDocumentoXml + ": acquisti/servizi esteri non possono entrare automaticamente nel registro margine.");
                }
            }
            if ("REVERSE_CHARGE".equals(row.trattamento()) && natureCode.isBlank()
                    && !Set.of("TD16", "TD17", "TD18", "TD19").contains(tipoDocumentoXml)) {
                blockers.add("Reverse charge senza Natura N6: indicare un tipo documento integrativo coerente (TD16-TD19).");
            }
            if (row.numeroRiga() != null && row.numeroRiga() != expectedNumber) {
                blockers.add("Numerazione non coerente alla riga " + expectedNumber + ".");
                index++;
                continue;
            }
            if (row.trattamento() == null || !TRATTAMENTI.contains(row.trattamento())
                    || "DA_VERIFICARE".equals(row.trattamento()) || row.classificazione() == null
                    || !CLASSIFICAZIONI.contains(row.classificazione()) || "DA_VERIFICARE".equals(row.classificazione())
                    || !coerenteClassificazione(row.classificazione(), row.trattamento(), request.direzione())
                    || !coerenteNatura(original.path("natura").asText(null), row.trattamento(),
                    original.path("riferimentoNormativo").asText(null), row.classificazione())
                    || !coerenteTipoDocumento(documento.getTipo(), row.classificazione())) {
                blockers.add("Classificazione IVA non completata alla riga " + expectedNumber + ".");
            }
            BigDecimal aliquota = dec(original.path("aliquotaIva"));
            BigDecimal imponibile = row.imponibileConfermato() == null ? dec(original.path("imponibile")) : row.imponibileConfermato();
            BigDecimal imposta = row.impostaConfermata() == null ? dec(original.path("imposta")) : row.impostaConfermata();
            if (imponibile == null || imposta == null) blockers.add("Imponibile/imposta mancanti alla riga " + expectedNumber + ".");
            if ((imponibile != null && imponibile.scale() > 2) || (imposta != null && imposta.scale() > 2))
                blockers.add("Imponibile/imposta devono essere espressi al massimo a due decimali alla riga " + expectedNumber + ".");
            if ("ORDINARIO".equals(row.trattamento()) && (aliquota == null || aliquota.signum() <= 0)) {
                blockers.add("Aliquota ordinaria non valida alla riga " + expectedNumber + ".");
            }
            if ("REVERSE_CHARGE".equals(row.trattamento()) && (row.aliquotaConfermata() == null || row.aliquotaConfermata().signum() <= 0
                    || row.aliquotaConfermata().compareTo(new BigDecimal("100")) >= 0 || row.aliquotaConfermata().scale() > 2)) {
                blockers.add("Aliquota di integrazione reverse charge da indicare alla riga " + expectedNumber + ".");
            }
            if (("ORDINARIO".equals(row.trattamento()) || "REVERSE_CHARGE".equals(row.trattamento())) && request.direzione().equals("ACQUISTO")) {
                BigDecimal pct = row.percentualeDetraibilita();
                if (pct == null || pct.signum() < 0 || pct.compareTo(new BigDecimal("100")) > 0) {
                    blockers.add("Detraibilità da determinare alla riga " + expectedNumber + "; non viene dedotta automaticamente.");
                }
            }
            BigDecimal rateForCalculation = "REVERSE_CHARGE".equals(row.trattamento()) && row.aliquotaConfermata() != null ? row.aliquotaConfermata() : aliquota;
            BigDecimal expected = calcolaImposta(imponibile, rateForCalculation,
                "REVERSE_CHARGE".equals(row.trattamento()) ? null : original.path("natura").asText(null));
            BigDecimal delta = expected == null || imposta == null ? null : money(imposta.subtract(expected));
            if (expected != null && delta != null && delta.abs().compareTo(TOLLERANZA) > 0) {
                blockers.add("Differenza IVA superiore alla tolleranza alla riga " + expectedNumber + ".");
            }
            if (row.classificazione() != null && row.classificazione().contains("MARGINE")) {
                Long vehicleId;
                try { vehicleId = row.veicoloId() == null ? null : Long.valueOf(row.veicoloId()); }
                catch (NumberFormatException e) { vehicleId = null; }
                if (vehicleId == null || !autoRepository.existsById(vehicleId)) {
                    blockers.add("Veicolo non presente nel parco auto VECTO alla riga " + expectedNumber + ".");
                }
                if ((row.classificazione().startsWith("VENDITA_VEICOLO")
                        || row.classificazione().startsWith("NOTA_CREDITO_VENDITA")
                        || row.classificazione().startsWith("NOTA_DEBITO_VENDITA"))
                        && (row.aliquotaMargine() == null || row.aliquotaMargine().signum() <= 0
                            || row.aliquotaMargine().compareTo(new BigDecimal("100")) >= 0 || row.aliquotaMargine().scale() > 2))
                    blockers.add("Aliquota di ripartizione margine mancante alla riga " + expectedNumber + ".");
                if (row.classificazione().startsWith("NOTA_") && (row.documentoOrigineId() == null || row.documentoOrigineId().isBlank()))
                    blockers.add("Documento origine mancante per la nota alla riga " + expectedNumber + ".");
                if (row.classificazione().startsWith("SPESA_") && (!row.ammessaAlMargine() || row.tipoSpesa() == null))
                    blockers.add("La spesa richiede tipo e ammissibilità al margine espliciti alla riga " + expectedNumber + ".");
            }
            if (row.percentualeDetraibilita() != null &&
                    (row.percentualeDetraibilita().signum() < 0 || row.percentualeDetraibilita().compareTo(new BigDecimal("100")) > 0
                        || row.percentualeDetraibilita().scale() > 2)) {
                blockers.add("Percentuale detraibilità fuori dall'intervallo 0-100 alla riga " + expectedNumber + ".");
            }
            if (row.classificazione() != null && row.classificazione().contains("MARGINE") && !row.ammessaAlMargine()) {
                blockers.add("Riga " + expectedNumber + ": la scelta margine richiede conferma esplicita dell'ammissibilità documentale del veicolo/spesa.");
            }
            if (row.classificazione() != null && !row.classificazione().contains("MARGINE") && row.ammessaAlMargine()) {
                blockers.add("Riga " + expectedNumber + ": il bene risulta dichiarato ammissibile al margine; il metodo globale non consente l'opzione ordinaria per singola cessione. Verificare e correggere la valutazione di ammissibilità.");
            }
            if (row.classificazione() != null && row.classificazione().contains("MARGINE")) {
                String nature = original.path("natura").asText("");
                if (nature.startsWith("N1") || nature.startsWith("N3") || nature.startsWith("N6")) {
                    blockers.add("Natura " + nature + " non è inclusa nel margine globale automatico: fuori campo, esportazioni e reverse charge richiedono un flusso fiscale dedicato e verifica del commercialista.");
                }
                if (row.classificazione().startsWith("SPESA_ACCESSORIA_MARGINE")
                        && !"ACCESSORIA_ACQUISTO".equals(row.tipoSpesa())) {
                    blockers.add("La spesa accessoria può entrare nel margine solo se documentata come costo della fase di acquisto/riattazione, non come costo di vendita.");
                }
                if ((row.classificazione().startsWith("SPESA_RIPARAZIONE_MARGINE")
                        || row.classificazione().startsWith("SPESA_ACCESSORIA_MARGINE"))
                        && (row.percentualeDetraibilita() == null || row.percentualeDetraibilita().signum() != 0)) {
                    blockers.add("Per riparazioni e spese accessorie direttamente riferibili al veicolo in regime del margine l'IVA è indetraibile: indicare 0% e includere il lordo nel costo.");
                }
                if ((row.classificazione().startsWith("ACQUISTO_VEICOLO_MARGINE")
                        || row.classificazione().startsWith("NOTA_CREDITO_ACQUISTO_MARGINE")
                        || row.classificazione().startsWith("NOTA_DEBITO_ACQUISTO_MARGINE"))
                        && (row.percentualeDetraibilita() == null || row.percentualeDetraibilita().signum() != 0)) {
                    blockers.add("L'IVA sull'acquisto del bene in regime del margine non è detraibile: indicare 0%.");
                }
            }
            ObjectNode saved = mapper.createObjectNode();
            saved.put("numeroRiga", expectedNumber);
            saved.put("trattamento", row.trattamento() == null ? "DA_VERIFICARE" : row.trattamento());
            saved.put("classificazione", row.classificazione() == null ? "" : row.classificazione());
            saved.put("imponibileConfermato", imponibile);
            saved.put("impostaConfermata", imposta);
            if (expected != null) saved.put("impostaAttesa", expected);
            if (delta != null) saved.put("differenzaImposta", delta);
            if (row.percentualeDetraibilita() != null) saved.put("percentualeDetraibilita", row.percentualeDetraibilita());
            if (row.aliquotaConfermata() != null) saved.put("aliquotaConfermata", row.aliquotaConfermata());
            saved.put("ammessaAlMargine", row.ammessaAlMargine());
            if (row.tipoSpesa() != null) saved.put("tipoSpesa", row.tipoSpesa());
            if (row.veicoloId() != null) saved.put("veicoloId", row.veicoloId());
            if (row.aliquotaMargine() != null) saved.put("aliquotaMargine", row.aliquotaMargine());
            if (row.documentoOrigineId() != null) saved.put("documentoOrigineId", row.documentoOrigineId());
            saved.set("xmlOriginale", original.deepCopy());
            confirmedRows.add(saved);
            index++;
        }
        if (!blockers.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, String.join(" ", blockers));
        }

        ObjectNode revision = mapper.createObjectNode();
        revision.put("stato", "CONFERMATA_STAGING");
        revision.put("direzione", request.direzione());
        // Propaga la direzione validata nello snapshot: le viste annuali e trimestrali
        // non devono riproporre come ambigua una direzione già confermata.
        root.put("direzioneConfermata", request.direzione());
        root.put("direzioneManuale", request.direzione());
        revision.put("utente", utenteCorrente());
        revision.put("confermataIl", Instant.now().toString());
        revision.put("motivo", request.motivo() == null ? "" : request.motivo());
        revision.set("righe", confirmedRows);

        ArrayNode audit = root.withArray("auditRevisioneIva");
        ObjectNode event = mapper.createObjectNode();
        event.put("utente", utenteCorrente());
        event.put("data", Instant.now().toString());
        event.put("azione", previous.isMissingNode() || previous.isNull() ? "CONFERMA_STAGING" : "RETTIFICA_STAGING");
        event.put("motivo", request.motivo() == null ? "" : request.motivo());
        if (!previous.isMissingNode() && !previous.isNull()) event.set("prima", previous.deepCopy());
        event.set("dopo", revision.deepCopy());
        audit.add(event);
        revision.put("numeroVersione", audit.size());
        root.set("revisioneIva", revision);
        documento.setDatiEstratti(serializza(root));
        documenti.save(documento);
        // L'apprendimento registra esclusivamente revisioni persistite e confermate da account autorizzati.
        if (apprendimentoSupervisionato != null) {
            apprendimentoSupervisionato.registraConferma(documento, root, revision, utenteCorrente());
        }
        return anteprimaDocumento(documento);
    }

    @Transactional
    public Map<String, Object> prevalidaN5(Long documentoId,
            com.example.gestionale_auto.iva.dto.PrevalidazioneMargineN5Request request) {
        DocumentoAmministrativo documento = documenti.findByIdForUpdate(documentoId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento non trovato."));
        if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Documento archiviato: riattivarlo con ripristino controllato prima di modificare la revisione IVA.");
        }
        verificaPeriodoAperto(documento.getDataDocumento());
        ObjectNode root = snapshot(documento.getDatiEstratti());
        if (!quadraturaSnapshotOk(root)) throw new ResponseStatusException(HttpStatus.CONFLICT,
            "Quadratura XML non validata/versione parser obsoleta: rianalizzare prima della prevalidazione N5.");
        JsonNode rows = righeIvaDocumento(root);
        String direction = direzioneDocumento(documento, root);
        String tipoDocumentoXml = root.path("campiDocumento").path("tipoDocumento").asText(
            root.path("tipoDocumentoXmlManuale").asText(root.path("tipoDocumentoXml").asText(""))).toUpperCase();
        Long veicoloId;
        try { veicoloId = request == null ? null : Long.valueOf(request.veicoloId()); }
        catch (NumberFormatException e) { veicoloId = null; }
        if (veicoloId == null || !autoRepository.existsById(veicoloId)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "VEICOLO_MANCANTE: il veicolo selezionato non esiste nel parco auto VECTO (riga 1). Nessuna classificazione N5 applicata.");
        }
        if (!metodoMargineGlobaleConfermato(documento.getDataDocumento())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "REGIME_NON_VALIDATO: il metodo del margine globale deve essere confermato e valido alla data del documento. N5 resta DA_VERIFICARE (riga 1).");
        }
        if (request == null || request.veicoloId() == null || request.veicoloId().isBlank()
                || request.aliquotaMargine() == null || request.aliquotaMargine().signum() <= 0
                || request.aliquotaMargine().compareTo(new BigDecimal("100")) >= 0
                || request.motivo() == null || request.motivo().isBlank()
                || request.tipologiaCedente() == null || !Set.of("PRIVATO", "RIVENDITORE_MARGINE",
                    "FRANCHIGIA_UE", "ESENTE_NON_DETRAIBILITA", "ALTRO").contains(request.tipologiaCedente())
                || !Boolean.TRUE.equals(request.provenienzaVerificata())
                || !Boolean.TRUE.equals(request.mancataDetrazioneDocumentata())
                || request.riferimentoProva() == null || request.riferimentoProva().isBlank()
                || !Set.of("ACQUISTO", "VENDITA").contains(direction)
                || !Set.of("TD01", "TD24", "TD25").contains(tipoDocumentoXml)
                || (documento.getTipo() != DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
                    && documento.getTipo() != DocumentoAmministrativo.Tipo.FATTURA_VENDITA)
                || !rows.isArray() || rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "PROVE_N5_INCOMPLETE: prevalidazione N5 richiede fattura acquisto/vendita, direzione certa, veicolo, aliquota, motivazione, provenienza e mancata detrazione documentate (riga 1). N5 resta DA_VERIFICARE.");
        }
        for (JsonNode row : rows) {
            if (!"N5".equalsIgnoreCase(row.path("natura").asText(""))
                    || dec(row.path("imposta")) == null || dec(row.path("imposta")).signum() != 0
                    || !"I".equalsIgnoreCase(row.path("esigibilitaIva").asText("I"))) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Prevalidazione massiva consentita solo per documenti composti esclusivamente da righe N5 con imposta zero ed esigibilità immediata.");
            }
        }
        JsonNode previous = root.path("prevalidazioneMargineN5");
        ObjectNode validated = mapper.createObjectNode();
        validated.put("ammessaAlMargine", true);
        validated.put("veicoloId", request.veicoloId());
        validated.put("aliquotaMargine", request.aliquotaMargine());
        validated.put("direzione", direction);
        validated.put("utente", utenteCorrente());
        validated.put("data", Instant.now().toString());
        validated.put("motivo", request.motivo());
        validated.put("tipologiaCedente", request.tipologiaCedente());
        validated.put("provenienzaVerificata", request.provenienzaVerificata());
        validated.put("mancataDetrazioneDocumentata", request.mancataDetrazioneDocumentata());
        validated.put("riferimentoProva", request.riferimentoProva());
        root.set("prevalidazioneMargineN5", validated);
        ArrayNode audit = root.withArray("auditRevisioneIva");
        ObjectNode event = mapper.createObjectNode();
        event.put("utente", utenteCorrente());
        event.put("data", Instant.now().toString());
        event.put("azione", "PREVALIDAZIONE_N5_MARGINE");
        event.put("motivo", request.motivo());
        event.put("tipologiaCedente", request.tipologiaCedente());
        event.put("riferimentoProva", request.riferimentoProva());
        event.put("provenienzaVerificata", request.provenienzaVerificata());
        event.put("mancataDetrazioneDocumentata", request.mancataDetrazioneDocumentata());
        if (!previous.isMissingNode() && !previous.isNull()) event.set("prima", previous.deepCopy());
        event.set("dopo", validated.deepCopy());
        audit.add(event);
        documento.setDatiEstratti(serializza(root));
        documenti.save(documento);
        return Map.of("documentoId", documentoId, "prevalidata", true,
            "veicoloId", request.veicoloId(), "aliquotaMargine", request.aliquotaMargine(),
            "nota", "Prevalidazione N5 salvata con audit; non è una conferma IVA e non alimenta registri o liquidazioni.");
    }

    @Transactional(readOnly = true)
    public Map<String, Object> anteprimaConfermaMassiva(RevisioneIvaMassivaRequest request) {
        validaRichiestaMassiva(request);
        List<com.example.gestionale_auto.model.Auto> autos = autoRepository.findAll();
        Set<Long> autoIds = autos.stream().map(com.example.gestionale_auto.model.Auto::getId)
            .filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        ConfigurazioneIva configurazione = configurazioniIva.findById(1L).orElse(null);
        List<RegolaClassificazioneIva> regoleAttive = caricaRegoleAttive();
        List<DocumentoAmministrativo> selected = new ArrayList<>();
        List<Map<String, Object>> eleggibili = new ArrayList<>();
        List<Map<String, Object>> esclusi = new ArrayList<>();
        Map<String, Map<String, Object>> groups = new TreeMap<>();
        int rowsCount = 0;
        for (Long id : request.documentoIds()) {
            DocumentoAmministrativo d = documenti.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento #" + id + " non trovato."));
            selected.add(d);
            if (d.getDataDocumento().isBefore(request.dal()) || d.getDataDocumento().isAfter(request.al())) {
                esclusi.add(Map.of("documentoId", id, "motivi", List.of("FUORI_PERIODO")));
                continue;
            }
            boolean snapshotAssente = d.getDatiEstratti() == null || d.getDatiEstratti().isBlank();
            if (snapshotAssente) {
                esclusi.add(Map.of("documentoId", id, "motivi", List.of("SNAPSHOT_ASSENTE_NON_RIANALIZZABILE")));
                continue;
            }
            ObjectNode root = snapshot(d.getDatiEstratti());
            if (d.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO
                    || "CONFERMATA_STAGING".equals(root.path("revisioneIva").path("stato").asText())) {
                esclusi.add(Map.of("documentoId", id, "motivi", List.of("GIA_CONFERMATO_O_ARCHIVIATO")));
                continue;
            }
            Map<String, Object> assessment = valutazioneEleggibilita(d, root, righeIvaDocumento(root), root.path("revisioneIva"), autoIds, regoleAttive, configurazione);
            if (Boolean.TRUE.equals(assessment.get("eleggibileMassiva"))) {
                eleggibili.add(Map.of("documentoId", id, "numeroDocumento", Objects.toString(d.getNumeroDocumento(), ""),
                    "righe", righeIvaDocumento(root).size(), "esito", assessment.get("statoEleggibilita")));
                JsonNode rows = righeIvaDocumento(root);
                String direction = direzioneDocumento(d, root);
                for (JsonNode row : rows) {
                    rowsCount++;
                    String key = direction + " | " + Objects.toString(row.path("aliquotaIva").asText(null), "—")
                        + " | " + Objects.toString(row.path("natura").asText(null), "—")
                        + " | REGIME_MARGINE";
                    Map<String, Object> group = groups.computeIfAbsent(key, ignored -> {
                        Map<String, Object> value = new LinkedHashMap<>();
                        value.put("chiave", key); value.put("documenti", new LinkedHashSet<Long>());
                        value.put("righe", 0); value.put("imponibile", ZERO); value.put("imposta", ZERO);
                        return value;
                    });
                    @SuppressWarnings("unchecked")
                    Set<Long> groupDocuments = (Set<Long>) group.get("documenti");
                    groupDocuments.add(id);
                    group.put("righe", ((Integer) group.get("righe")) + 1);
                    group.put("imponibile", ((BigDecimal) group.get("imponibile")).add(nvl(dec(row.path("imponibile")))));
                    group.put("imposta", ((BigDecimal) group.get("imposta")).add(nvl(dec(row.path("imposta")))));
                }
            } else {
                @SuppressWarnings("unchecked")
                List<String> reasons = (List<String>) assessment.getOrDefault("eccezioniEleggibilita", List.of("STATO_NON_ELEGGIBILE"));
                esclusi.add(Map.of("documentoId", id, "motivi", reasons));
            }
        }
        String token = tokenMassiva(request, selected);
        List<Map<String, Object>> grouped = groups.values().stream().map(group -> {
            Map<String, Object> value = new LinkedHashMap<>(group);
            value.put("documenti", ((Set<?>) group.get("documenti")).size());
            return value;
        }).toList();
        Map<String, Object> previewResult = new LinkedHashMap<>();
        previewResult.put("dal", request.dal());
        previewResult.put("al", request.al());
        previewResult.put("documentiSelezionati", selected.size());
        previewResult.put("documentiEleggibili", eleggibili.size());
        previewResult.put("documentiEsclusi", esclusi.size());
        previewResult.put("righeEleggibili", rowsCount);
        previewResult.put("eleggibili", eleggibili);
        previewResult.put("esclusi", esclusi);
        previewResult.put("gruppi", grouped);
        previewResult.put("previewToken", token);
        previewResult.put("tokenScadeConQualsiasiModifica", true);
        previewResult.put("effettiPrevisti", "Solo conferma classificazione nello snapshot amministrativo; nessuna registrazione IVA validata, registro, liquidazione, F24 o prima nota.");
        return previewResult;
    }

    private void validaRichiestaMassiva(RevisioneIvaMassivaRequest request) {
        if (request == null || request.dal() == null || request.al() == null || request.dal().isAfter(request.al())
                || request.documentoIds() == null || request.documentoIds().isEmpty()
                || request.documentoIds().size() > 5 || request.documentoIds().stream().anyMatch(Objects::isNull)
                || new HashSet<>(request.documentoIds()).size() != request.documentoIds().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "La conferma massiva accetta da 1 a 5 documenti distinti per blocco.");
        }
    }

    private String tokenMassiva(RevisioneIvaMassivaRequest request, List<DocumentoAmministrativo> documents) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            StringBuilder snapshot = new StringBuilder("PARSER=4|RULE_ENGINE=1|").append(request.dal()).append('|').append(request.al());
            for (int i = 0; i < documents.size(); i++) {
                DocumentoAmministrativo d = documents.get(i);
                snapshot.append('|').append(request.documentoIds().get(i)).append('|')
                    .append(d.getStato()).append('|').append(d.getDataDocumento()).append('|')
                    .append(Objects.toString(d.getDatiEstratti(), ""));
            }
            ConfigurazioneIva config = configurazioniIva.findById(1L).orElse(null);
            snapshot.append("|CONFIG|").append(config == null ? "MISSING" : config.getRegimeFiscale())
                .append('|').append(config == null ? "MISSING" : config.getMetodoMargine())
                .append('|').append(config == null ? "MISSING" : config.getStato())
                .append('|').append(config == null ? "MISSING" : Objects.toString(config.getValidaDal(), ""));
            return HexFormat.of().formatHex(digest.digest(snapshot.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 non disponibile", e);
        }
    }

    @Transactional
    public Map<String, Object> confermaMassiva(RevisioneIvaMassivaRequest request) {
        validaRichiestaMassiva(request);
        if (request.previewToken() == null || !request.previewToken().matches("[a-f0-9]{64}")
                || request.operazioneId() == null || request.operazioneId().isBlank()
                || request.operazioneId().length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Esecuzione massiva: previewToken valido e operazioneId sono obbligatori.");
        }
        List<DocumentoAmministrativo> lockedDocuments = new ArrayList<>();
        boolean allAlreadyExecuted = true;
        for (Long id : request.documentoIds()) {
            DocumentoAmministrativo locked = documenti.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento #" + id + " non trovato."));
            lockedDocuments.add(locked);
            ObjectNode snapshot = snapshot(locked.getDatiEstratti());
            boolean sameOperation = "CONFERMATA_STAGING".equals(snapshot.path("revisioneIva").path("stato").asText())
                && request.operazioneId().equals(snapshot.path("revisioneIva").path("operazioneId").asText());
            allAlreadyExecuted &= sameOperation;
        }
        if (allAlreadyExecuted) {
            return Map.of("richiesti", request.documentoIds().size(), "confermatiStaging", 0,
                "giaConfermati", request.documentoIds().size(), "bloccati", 0, "atomico", true,
                "idempotente", true, "operazioneId", request.operazioneId(),
                "nota", "Operazione già eseguita: nessuna seconda scrittura.");
        }
        String currentToken = tokenMassiva(request, lockedDocuments);
        if (!currentToken.equals(request.previewToken())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Anteprima scaduta: documento, XML, classificazione, parser o periodo sono cambiati. Generare una nuova anteprima.");
        }

        // Fase 1: preflight completo con lock. Nessun documento viene scritto se anche un solo elemento è bloccato.
        Map<Long, RevisioneIvaDocumentoRequest> piano = new LinkedHashMap<>();
        List<Map<String, Object>> esiti = new ArrayList<>();
        int giaConfermati = 0;
        List<String> blockers = new ArrayList<>();
        for (Long id : request.documentoIds()) {
            DocumentoAmministrativo d = documenti.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento #" + id + " non trovato."));
            if (d.getDataDocumento().isBefore(request.dal()) || d.getDataDocumento().isAfter(request.al())) {
                blockers.add("Documento #" + id + ": fuori dal periodo selezionato.");
                continue;
            }
            verificaPeriodoAperto(d.getDataDocumento());
            ObjectNode root = snapshot(d.getDatiEstratti());
            if (!quadraturaSnapshotOk(root)) {
                blockers.add("Documento #" + id + ": snapshot stale o quadratura XML non valida.");
                continue;
            }
            if ("CONFERMATA_STAGING".equals(root.path("revisioneIva").path("stato").asText())) {
                blockers.add("Documento #" + id + ": già confermato con un'altra operazione; non viene sovrascritto.");
                continue;
            }
            JsonNode riepiloghi = righeIvaDocumento(root);
            String direction = direzioneDocumento(d, root);
            boolean candidate = ("ACQUISTO".equals(direction) || "VENDITA".equals(direction))
                && riepiloghi.isArray() && !riepiloghi.isEmpty()
                && (d.getTipo() == DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
                    || d.getTipo() == DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
            JsonNode prevalidation = root.path("prevalidazioneMargineN5");
            String vehicleId = prevalidation.path("veicoloId").asText("");
            Long vehicle = null;
            try { if (!vehicleId.isBlank()) vehicle = Long.valueOf(vehicleId); } catch (NumberFormatException ignored) { }
            BigDecimal marginRate = dec(prevalidation.path("aliquotaMargine"));
            boolean eligibilityDocumented = prevalidation.path("ammessaAlMargine").asBoolean(false);
            String sourceType = prevalidation.path("tipologiaCedente").asText("");
            boolean provenanceVerified = prevalidation.path("provenienzaVerificata").asBoolean(false);
            boolean noUpstreamDeduction = prevalidation.path("mancataDetrazioneDocumentata").asBoolean(false);
            String evidenceReference = prevalidation.path("riferimentoProva").asText("");
            String reason = prevalidation.path("motivo").asText("");
            List<RigaRevisioneIvaRequest> rows = new ArrayList<>();
            if (candidate) {
                int n = 0;
                for (JsonNode original : riepiloghi) {
                    n++;
                    String nature = original.path("natura").asText("");
                    BigDecimal taxable = dec(original.path("imponibile"));
                    BigDecimal tax = dec(original.path("imposta"));
                    String exigibility = original.path("esigibilitaIva").asText("I");
                    if (!"N5".equalsIgnoreCase(nature) || !eligibilityDocumented
                            || !Set.of("PRIVATO", "RIVENDITORE_MARGINE", "FRANCHIGIA_UE", "ESENTE_NON_DETRAIBILITA").contains(sourceType)
                            || !provenanceVerified
                            || !noUpstreamDeduction || evidenceReference.isBlank() || reason.isBlank()
                            || !metodoMargineGlobaleConfermato(d.getDataDocumento())
                            || taxable == null || tax == null || tax.signum() != 0
                            || !"I".equalsIgnoreCase(exigibility) || vehicle == null || !autoRepository.existsById(vehicle)
                            || marginRate == null || marginRate.signum() <= 0
                            || marginRate.compareTo(new BigDecimal("100")) >= 0) {
                        candidate = false;
                        break;
                    }
                    String classification = "VENDITA".equals(direction)
                        ? "VENDITA_VEICOLO_MARGINE" : "ACQUISTO_VEICOLO_MARGINE";
                    rows.add(new RigaRevisioneIvaRequest(n, "REGIME_MARGINE", taxable, tax,
                        "ACQUISTO".equals(direction) ? ZERO : null,
                        null, classification, true, null, vehicleId, marginRate, null));
                }
            }
            if (!candidate) {
                blockers.add("Documento #" + id + ": massiva ammessa solo per N5 con veicolo esistente, provenienza e mancata detrazione documentate, aliquota, quadratura e periodo aperto.");
                continue;
            }
            piano.put(id, new RevisioneIvaDocumentoRequest(direction, "Prevalidazione N5: " + reason, rows));
        }

        if (!blockers.isEmpty()) {
            for (String blocker : blockers) esiti.add(Map.of("esito", "BLOCCATO", "motivo", blocker));
            return Map.of("richiesti", request.documentoIds().size(), "confermatiStaging", 0,
                "giaConfermati", giaConfermati, "bloccati", blockers.size(), "atomico", true,
                "elementi", esiti, "nota", "Preflight atomico: nessuna nuova classificazione è stata salvata perché almeno un documento è bloccato.");
        }

        // Fase 2: tutte le verifiche sono passate. Qualsiasi errore non gestito annulla l'intera transazione.
        int confermati = 0;
        for (Map.Entry<Long, RevisioneIvaDocumentoRequest> entry : piano.entrySet()) {
            conferma(entry.getKey(), entry.getValue());
            DocumentoAmministrativo savedDocument = documenti.findByIdForUpdate(entry.getKey())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento non trovato dopo la classificazione."));
            ObjectNode savedRoot = snapshot(savedDocument.getDatiEstratti());
            ObjectNode revision = (ObjectNode) savedRoot.path("revisioneIva");
            revision.put("operazioneId", request.operazioneId());
            ArrayNode audit = savedRoot.withArray("auditRevisioneIva");
            ObjectNode event = mapper.createObjectNode();
            event.put("utente", utenteCorrente());
            event.put("data", Instant.now().toString());
            event.put("azione", "CONFERMA_MASSIVA_STAGING");
            event.put("operazioneId", request.operazioneId());
            event.put("motivo", "Classificazione N5 massiva dopo preview token.");
            event.set("dopo", revision.deepCopy());
            audit.add(event);
            savedDocument.setDatiEstratti(serializza(savedRoot));
            documenti.save(savedDocument);
            confermati++;
            esiti.add(Map.of("documentoId", entry.getKey(), "esito", "CONFERMATO_STAGING",
                "operazioneId", request.operazioneId(),
                "motivo", "Classificazione N5 prevalidata con prova strutturata. Nessuna registrazione IVA validata o liquidazione alimentata."));
        }
        return Map.of("richiesti", request.documentoIds().size(), "confermatiStaging", confermati,
            "giaConfermati", giaConfermati, "bloccati", 0, "atomico", true,
            "idempotente", false, "operazioneId", request.operazioneId(), "elementi", esiti,
            "nota", "Operazione atomica di sola classificazione nello snapshot; non è validazione IVA, registrazione, liquidazione o contabilizzazione.");
    }

    @Transactional
    public Map<String, Object> riapri(Long documentoId, String motivo) {
        return cambiaStatoRevisione(documentoId, motivo, "DA_CONFERMARE", "RIAPERTURA_STAGING");
    }

    @Transactional
    public Map<String, Object> storna(Long documentoId, String motivo) {
        return cambiaStatoRevisione(documentoId, motivo, "STORNATA_STAGING", "STORNO_STAGING");
    }

    private Map<String, Object> cambiaStatoRevisione(Long documentoId, String motivo, String stato, String azione) {
        if (motivo == null || motivo.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Indicare il motivo dell'operazione.");
        }
        DocumentoAmministrativo documento = documenti.findByIdForUpdate(documentoId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento non trovato."));
        verificaPeriodoAperto(documento.getDataDocumento());
        ObjectNode root = snapshot(documento.getDatiEstratti());
        JsonNode precedente = root.path("revisioneIva");
        String statoPrecedente = precedente.path("stato").asText("");
        boolean consentito = "RIAPERTURA_STAGING".equals(azione)
            ? Set.of("CONFERMATA_STAGING", "STORNATA_STAGING").contains(statoPrecedente)
            : "CONFERMATA_STAGING".equals(statoPrecedente);
        if (precedente.isMissingNode() || precedente.isNull() || !consentito) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Stato revisione incompatibile con riapertura o storno richiesto.");
        }
        ObjectNode dopo = (ObjectNode) precedente.deepCopy();
        dopo.put("stato", stato);
        dopo.put("motivoOperazione", motivo);
        dopo.put("operazioneDa", utenteCorrente());
        dopo.put("operazioneIl", Instant.now().toString());
        ArrayNode audit = root.withArray("auditRevisioneIva");
        ObjectNode event = mapper.createObjectNode();
        event.put("utente", utenteCorrente());
        event.put("data", Instant.now().toString());
        event.put("azione", azione);
        event.put("motivo", motivo);
        event.set("prima", precedente.deepCopy());
        event.set("dopo", dopo.deepCopy());
        audit.add(event);
        dopo.put("numeroVersione", audit.size());
        root.set("revisioneIva", dopo);
        documento.setDatiEstratti(serializza(root));
        documenti.save(documento);
        return anteprimaDocumento(documento);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> anteprimaAggregata(LocalDate dal, LocalDate al, BigDecimal riportoNegativoIniziale,
                                                   BigDecimal creditoIvaPrecedente) {
        validaPeriodo(dal, al);
        if (!trimestreValido(dal, al)) {
            boolean annoIntero = dal.getDayOfYear() == 1 && al.equals(LocalDate.of(dal.getYear(), 12, 31));
            String message = annoIntero
                ? "L'intervallo selezionato è annuale. La revisione annuale è solo informativa: selezionare un trimestre solare per la simulazione della liquidazione margine."
                : "La simulazione della liquidazione margine richiede un trimestre solare completo; per la revisione informativa selezionare l'intero anno.";
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
        Map<String, BigDecimal> imponibiliXml = new TreeMap<>();
        Map<String, BigDecimal> imposteXml = new TreeMap<>();
        Map<String, BigDecimal> imposteAttese = new TreeMap<>();
        Map<String, BigDecimal> imponibiliConfermati = new TreeMap<>();
        Map<String, BigDecimal> imposteConfermate = new TreeMap<>();
        Map<String, BigDecimal> differenzeConfermate = new TreeMap<>();
        Map<String, Set<Long>> documentiPerGruppo = new TreeMap<>();
        Map<String, Integer> riepiloghiPerGruppo = new TreeMap<>();
        Map<String, Integer> righePerGruppo = new TreeMap<>();
        BigDecimal imponibileAcquistiXmlTotale = ZERO, imponibileVenditeXmlTotale = ZERO;
        BigDecimal ivaDebito = ZERO, ivaCredito = ZERO;
        boolean quadraturaAggregataOk = true;
        List<MargineGlobaleSimulator.Movimento> movimentiMargine = new ArrayList<>();
        List<String> anomalie = new ArrayList<>();
        ScenarioAccumulator scenarioMargine = new ScenarioAccumulator();
        ScenarioAccumulator scenarioOrdinario = new ScenarioAccumulator();
        int confermati = 0, nonConfermati = 0, documentiAnalizzati = 0;
        int riepiloghiAnalizzati = 0, righeDettaglioAnalizzate = 0, documentiConQuadraturaOk = 0, documentiConQuadraturaKo = 0;
        Pageable pageRequest = PageRequest.of(0, 50);
        Page<DocumentoAmministrativo> page;
        do {
          page = documenti.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(dal, al, pageRequest);
          for (DocumentoAmministrativo d : page.getContent()) {
            if (d.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) continue;
            ObjectNode root = snapshot(d.getDatiEstratti());
            JsonNode xmlRows = righeIvaDocumento(root);
            if (!xmlRows.isArray() || xmlRows.isEmpty()) continue;
            documentiAnalizzati++;
            riepiloghiAnalizzati += xmlRows.size();
            righeDettaglioAnalizzate += root.path("campiDocumento").path("conteggioRigheDettaglio").asInt(0);
            String xmlDirection = direzioneDocumento(d, root);
            boolean revisioneConfermata = "CONFERMATA_STAGING".equals(root.path("revisioneIva").path("stato").asText());
            if (!quadraturaSnapshotOk(root)) {
                quadraturaAggregataOk = false;
                documentiConQuadraturaKo++;
                anomalie.add("Documento #" + d.getId() + ": quadratura XML assente, non valida o parser obsoleto; rianalisi obbligatoria. Escluso dagli scenari.");
            } else {
                documentiConQuadraturaOk++;
                accumulaScenari(scenarioMargine, scenarioOrdinario, d, root, xmlRows, xmlDirection, revisioneConfermata);
            }
            BigDecimal documentSign = "NOTA_CREDITO".equals(d.getTipo().name()) ? new BigDecimal("-1") : BigDecimal.ONE;
            Set<String> detailGroupsCountedForDocument = new HashSet<>();
            for (JsonNode xmlRow : xmlRows) {
                String key = xmlDirection + "|Aliquota " + Objects.toString(xmlRow.path("aliquotaIva").asText(null), "—")
                    + "|Natura " + Objects.toString(xmlRow.path("natura").asText(null), "—")
                    + "|Esigibilità " + Objects.toString(xmlRow.path("esigibilitaIva").asText(null), "I");
                BigDecimal xmlBase = dec(xmlRow.path("imponibile"));
                imponibiliXml.merge(key, nvl(xmlBase).multiply(documentSign), BigDecimal::add);
                if ("ACQUISTO".equals(xmlDirection)) imponibileAcquistiXmlTotale = imponibileAcquistiXmlTotale.add(nvl(xmlBase).multiply(documentSign));
                else if ("VENDITA".equals(xmlDirection)) imponibileVenditeXmlTotale = imponibileVenditeXmlTotale.add(nvl(xmlBase).multiply(documentSign));
                documentiPerGruppo.computeIfAbsent(key, ignored -> new HashSet<>()).add(d.getId());
                riepiloghiPerGruppo.merge(key, 1, Integer::sum);
                if (detailGroupsCountedForDocument.add(key)) {
                    righePerGruppo.merge(key, contaDettagliPerGruppo(root, xmlRow.path("aliquotaIva"), xmlRow.path("natura")), Integer::sum);
                }
                BigDecimal xmlTax = dec(xmlRow.path("imposta"));
                String nature = xmlRow.path("natura").asText("");
                BigDecimal rate = dec(xmlRow.path("aliquotaIva"));
                String natureCode = nature.toUpperCase(Locale.ROOT);
                if (natureCode.startsWith("N1") && rate != null && rate.signum() > 0) {
                    anomalie.add("Documento #" + d.getId() + ": Natura N1 con aliquota positiva; codice Natura e aliquota incompatibili, documento da correggere prima di conferma e scenari.");
                } else if (!revisioneConfermata && (natureCode.startsWith("N1") || natureCode.startsWith("N4"))) {
                    anomalie.add("Documento #" + d.getId() + ": Natura " + natureCode
                        + " richiede classificazione manuale e riferimento normativo verificato; riga esclusa dagli scenari automatici finché non confermata.");
                }
                if (xmlTax != null) imposteXml.merge(key, xmlTax.multiply(documentSign), BigDecimal::add);
                BigDecimal expectedTax = calcolaImposta(dec(xmlRow.path("imponibile")), dec(xmlRow.path("aliquotaIva")), xmlRow.path("natura").asText(null));
                if (expectedTax != null) imposteAttese.merge(key, expectedTax.multiply(documentSign), BigDecimal::add);
            }

            JsonNode rev = root.path("revisioneIva");
            if (!"CONFERMATA_STAGING".equals(rev.path("stato").asText())) { nonConfermati++; continue; }
            confermati++;
            String direction = rev.path("direzione").asText("DA_VERIFICARE");
            for (JsonNode row : rev.path("righe")) {
                String treatment = row.path("trattamento").asText("DA_VERIFICARE");
                BigDecimal taxable = nvl(dec(row.path("imponibileConfermato")));
                BigDecimal tax = nvl(dec(row.path("impostaConfermata")));
                BigDecimal pct = nvl(dec(row.path("percentualeDetraibilita")));
                String classification = row.path("classificazione").asText("");
                JsonNode original = row.path("xmlOriginale");
                String key = direction + "|Aliquota " + Objects.toString(original.path("aliquotaIva").asText(null), "—")
                    + "|Natura " + Objects.toString(original.path("natura").asText(null), "—")
                    + "|Esigibilità " + Objects.toString(original.path("esigibilitaIva").asText(null), "I");
                imponibiliConfermati.merge(key, taxable.multiply(documentSign), BigDecimal::add);
                imposteConfermate.merge(key, tax.multiply(documentSign), BigDecimal::add);
                BigDecimal expectedConfirmed = dec(row.path("impostaAttesa"));
                if (expectedConfirmed != null) differenzeConfermate.merge(key, nvl(dec(row.path("differenzaImposta"))).multiply(documentSign), BigDecimal::add);

                String esigibilita = original.path("esigibilitaIva").asText("");
                if ("D".equalsIgnoreCase(esigibilita) || "S".equalsIgnoreCase(esigibilita)) {
                    anomalie.add("Documento #" + d.getId() + ", riga " + row.path("numeroRiga").asInt()
                        + ": esigibilità IVA " + esigibilita + " da verificare prima del saldo.");
                }
                if ("ALTRO".equals(treatment)) {
                    anomalie.add("Documento #" + d.getId() + ", riga " + row.path("numeroRiga").asInt()
                        + ": trattamento IVA ALTRO non incluso automaticamente nel saldo.");
                }

                if (classification.contains("MARGINE") && !"REGIME_MARGINE".equals(treatment) && !"REVERSE_CHARGE".equals(treatment)) {
                    anomalie.add("Documento #" + d.getId() + ", riga " + row.path("numeroRiga").asInt()
                        + ": classificazione margine associata a trattamento diverso da REGIME_MARGINE; esclusa dal saldo.");
                    continue;
                }
                if ("REGIME_MARGINE".equals(treatment) && !classification.contains("MARGINE")) {
                    anomalie.add("Documento #" + d.getId() + ", riga " + row.path("numeroRiga").asInt()
                        + ": trattamento REGIME_MARGINE senza classificazione margine coerente; esclusa dal saldo.");
                    continue;
                }
                if ("ORDINARIO".equals(treatment) && !classification.contains("MARGINE")) {
                    if ("VENDITA".equals(direction)) ivaDebito = ivaDebito.add(tax.multiply(documentSign));
                    else ivaCredito = ivaCredito.add(tax.multiply(pct).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP).multiply(documentSign));
                } else if ("REVERSE_CHARGE".equals(treatment)) {
                    BigDecimal rate = dec(row.path("aliquotaConfermata"));
                    if (rate == null) rate = dec(original.path("aliquotaIva"));
                    BigDecimal reverseTax = rate == null ? tax : money(taxable.multiply(rate).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP));
                    // Il reverse charge genera sempre IVA a debito; sulle riparazioni/accessorie
                    // inerenti a beni in margine la detrazione è esclusa (art. 36, c. 4).
                    ivaDebito = ivaDebito.add(reverseTax.multiply(documentSign));
                    if ("ACQUISTO".equals(direction) && !classification.contains("MARGINE")) {
                        ivaCredito = ivaCredito.add(reverseTax.multiply(pct).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP).multiply(documentSign));
                    }
                }
                if ("REGIME_MARGINE".equals(treatment) && classification.contains("MARGINE")) {
                    creaMovimentoMargine(movimentiMargine, d, row, direction, classification, dal, al);
                }
            }
          }
          if (page.hasNext()) pageRequest = page.nextPageable();
        } while (page.hasNext());
        if (riportoNegativoIniziale == null || riportoNegativoIniziale.signum() < 0 || riportoNegativoIniziale.scale() > 2) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Indicare il riporto negativo iniziale verificato; non viene assunto automaticamente pari a zero.");
        }
        if (creditoIvaPrecedente == null || creditoIvaPrecedente.signum() < 0 || creditoIvaPrecedente.scale() > 2) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Indicare il credito IVA precedente riconciliato, anche pari a zero; non viene assunto automaticamente.");
        }
        // Con aliquote multiple il simulatore ripartisce il margine positivo in proporzione ai corrispettivi per aliquota,
        // come previsto dalla disciplina dei registri del metodo globale (art. 38, c. 4, DL 41/1995).
        BigDecimal carry = riportoNegativoIniziale;
        MargineGlobaleSimulator.Risultato margine = quadraturaAggregataOk
            ? simulatoreMargine.simula(richiestaSimulatore(dal, al, carry, movimentiMargine)) : null;
        boolean completo = documentiAnalizzati > 0 && quadraturaAggregataOk
            && nonConfermati == 0 && anomalie.isEmpty()
            && margine != null && !margine.bloccato();
        BigDecimal saldo = completo ? money(ivaDebito.subtract(ivaCredito).add(margine.ivaSuMargine()).subtract(creditoIvaPrecedente)) : null;
        List<Map<String, Object>> gruppi = new ArrayList<>();
        Set<String> keys = new TreeSet<>(imponibiliXml.keySet());
        keys.addAll(imponibiliConfermati.keySet());
        for (String key : keys) {
            Map<String, Object> group = new LinkedHashMap<>();
            group.put("chiave", key);
            group.put("documentiDistinti", documentiPerGruppo.getOrDefault(key, Set.of()).size());
            group.put("numeroRiepiloghi", riepiloghiPerGruppo.getOrDefault(key, 0));
            group.put("numeroRigheDettaglio", righePerGruppo.getOrDefault(key, 0));
            group.put("imponibileXml", money(imponibiliXml.getOrDefault(key, ZERO)));
            group.put("imponibileConfermato", money(imponibiliConfermati.getOrDefault(key, ZERO)));
            group.put("impostaXml", money(imposteXml.getOrDefault(key, ZERO)));
            group.put("impostaCalcolata", money(imposteAttese.getOrDefault(key, ZERO)));
            group.put("differenzaImpostaXmlCalcolata", money(imposteXml.getOrDefault(key, ZERO).subtract(imposteAttese.getOrDefault(key, ZERO))));
            group.put("impostaConfermata", money(imposteConfermate.getOrDefault(key, ZERO)));
            group.put("differenzaImpostaConfermata", money(differenzeConfermate.getOrDefault(key, ZERO)));
            gruppi.add(group);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("versioneEndpoint", VectoBuildInfo.VERSION);
        result.put("versioneContratto", VectoBuildInfo.VERSION);
        result.put("dal", dal); result.put("al", al);
        result.put("documentiAnalizzati", documentiAnalizzati);
        result.put("totaleDocumenti", documentiAnalizzati);
        result.put("totaleDocumentiUnici", documentiAnalizzati);
        result.put("sommaDocumentiNeiGruppi", documentiPerGruppo.values().stream().mapToInt(Set::size).sum());
        result.put("riepiloghiAnalizzati", riepiloghiAnalizzati);
        result.put("righeDettaglioAnalizzate", righeDettaglioAnalizzate);
        result.put("documentiConQuadraturaOk", documentiConQuadraturaOk);
        result.put("documentiConQuadraturaKo", documentiConQuadraturaKo);
        result.put("documentiConfermati", confermati);
        result.put("documentiDaConfermare", nonConfermati);
        result.put("gruppiIva", gruppi);
        result.put("quadraturaDocumenti", Map.of("totale", documentiAnalizzati, "confermati", confermati,
            "daConfermare", nonConfermati, "coerente", documentiAnalizzati == confermati + nonConfermati));
        result.put("scenariStimati", quadraturaAggregataOk
            ? creaScenariStimati(scenarioMargine, scenarioOrdinario, riportoNegativoIniziale, creditoIvaPrecedente,
                imponibileAcquistiXmlTotale, imponibileVenditeXmlTotale)
            : Map.of("soloStima", true, "abilitati", false, "motivo", "Scenari sospesi: almeno un documento non supera la quadratura XML o usa un parser obsoleto.", "alimentazioneLiquidazione", false));
        result.put("totaleImpostaXml", money(imposteXml.values().stream().reduce(ZERO, BigDecimal::add)));
        result.put("totaleImpostaCalcolata", money(imposteAttese.values().stream().reduce(ZERO, BigDecimal::add)));
        result.put("differenzaImpostaXmlCalcolata", money(imposteXml.values().stream().reduce(ZERO, BigDecimal::add).subtract(imposteAttese.values().stream().reduce(ZERO, BigDecimal::add))));
        result.put("ivaDebitoOrdinariaEReverse", money(ivaDebito));
        result.put("ivaCreditoDetraibile", money(ivaCredito));
        result.put("creditoIvaPrecedente", money(creditoIvaPrecedente));
        result.put("riportoNegativoIniziale", money(riportoNegativoIniziale));
        result.put("margineGlobale", margine);
        result.put("quadraturaXmlAggregataCoerente", quadraturaAggregataOk);
        result.put("anomalie", anomalie);
        result.put("anteprimaCompleta", completo);
        result.put("saldoUfficialeDisponibile", completo);
        result.put("saldoIvaProposto", saldo);
        result.put("f24Proposto", saldo == null ? null : saldo.signum() > 0 ? saldo : ZERO);
        result.put("creditoDaRiportareProposto", saldo == null ? null : saldo.signum() < 0 ? saldo.abs() : ZERO);
        result.put("soloAnteprima", true);
        result.put("nota", "Anteprima completa solo se tutti i documenti XML sono confermati, non ci sono anomalie e il simulatore margine non è bloccato. Nessuna registrazione, liquidazione o delega F24 è stata creata.");
        return result;
    }

    private int contaDettagliPerGruppo(JsonNode root, JsonNode rate, JsonNode nature) {
        JsonNode fields = root.path("campiDocumento");
        JsonNode lines = fields.path("datiBeniServiziCompleti").path("DettaglioLinee");
        if (lines.isMissingNode() || lines.isNull()) {
            JsonNode body = fields.path("xmlCompleto").path("FatturaElettronicaBody");
            if (body.isArray() && body.size() == 1) body = body.get(0);
            lines = body.path("DatiBeniServizi").path("DettaglioLinee");
        }
        if (lines.isMissingNode() || lines.isNull()) return 0;
        int count = 0;
        if (lines.isArray()) {
            for (JsonNode line : lines) if (stessaChiaveIva(rate, nature, line.path("AliquotaIVA"), line.path("Natura"))) count++;
        } else if (stessaChiaveIva(rate, nature, lines.path("AliquotaIVA"), lines.path("Natura"))) count++;
        return count;
    }

    private boolean stessaChiaveIva(JsonNode rateA, JsonNode natureA, JsonNode rateB, JsonNode natureB) {
        BigDecimal a = dec(rateA), b = dec(rateB);
        boolean sameRate = a == null ? b == null : b != null && a.compareTo(b) == 0;
        return sameRate && natureA.asText("").equalsIgnoreCase(natureB.asText(""));
    }

    private static final class ScenarioAccumulator {
        BigDecimal acquistiMargine = ZERO;
        BigDecimal venditeMargine = ZERO;
        BigDecimal ivaDebitoOrdinaria = ZERO;
        BigDecimal ivaCreditoMassimo = ZERO;
        BigDecimal imponibileAcquistiScenario = ZERO;
        BigDecimal imponibileVenditeScenario = ZERO;
        Map<BigDecimal, BigDecimal> venditeMarginePerAliquota = new TreeMap<>();
        int documentiInclusi = 0;
        int righeIncluse = 0;
        int righeEscluse = 0;
        BigDecimal baseAcquistiConDetraibilita = ZERO;
        BigDecimal baseAcquistiDetraibilePonderata = ZERO;
    }

    private void accumulaScenari(ScenarioAccumulator margine, ScenarioAccumulator ordinario,
            DocumentoAmministrativo documento, JsonNode root, JsonNode xmlRows, String direction, boolean confirmed) {
        if (!Set.of("ACQUISTO", "VENDITA").contains(direction)) {
            margine.righeEscluse += xmlRows.size();
            ordinario.righeEscluse += xmlRows.size();
            return;
        }
        JsonNode revisionRows = root.path("revisioneIva").path("righe");
        boolean documentIncludedMargin = false;
        boolean documentIncludedOrdinary = false;
        BigDecimal sign = documento.getTipo() == DocumentoAmministrativo.Tipo.NOTA_CREDITO
            ? new BigDecimal("-1") : BigDecimal.ONE;
        for (int i = 0; i < xmlRows.size(); i++) {
            JsonNode xml = xmlRows.get(i);
            JsonNode saved = confirmed && revisionRows.isArray() && i < revisionRows.size() ? revisionRows.get(i) : mapper.createObjectNode();
            String nature = xml.path("natura").asText("");
            String treatment = saved.path("trattamento").asText("");
            String classification = saved.path("classificazione").asText("");
            boolean pending = !confirmed;
            if (confirmed && ((classification.contains("MARGINE") && !"REGIME_MARGINE".equals(treatment) && !"REVERSE_CHARGE".equals(treatment))
                    || ("REGIME_MARGINE".equals(treatment) && !classification.contains("MARGINE")))) {
                margine.righeEscluse++;
                ordinario.righeEscluse++;
                continue;
            }
            boolean manualNature = nature.toUpperCase(Locale.ROOT).startsWith("N1")
                || nature.toUpperCase(Locale.ROOT).startsWith("N4")
                || nature.toUpperCase(Locale.ROOT).startsWith("N2")
                || nature.toUpperCase(Locale.ROOT).startsWith("N3")
                || nature.toUpperCase(Locale.ROOT).startsWith("N6");
            boolean marginSelected = !manualNature && ("N5".equalsIgnoreCase(nature)
                || (confirmed && classification.contains("MARGINE") && "REGIME_MARGINE".equals(treatment))
                || (pending && nature.isBlank()));
            boolean ordinarySelected = !manualNature && (confirmed
                ? !marginSelected && "ORDINARIO".equals(treatment)
                : nature.isBlank());
            BigDecimal taxable = pending ? dec(xml.path("imponibile")) : dec(saved.path("imponibileConfermato"));
            BigDecimal tax = pending ? dec(xml.path("imposta")) : dec(saved.path("impostaConfermata"));
            BigDecimal rate = dec(xml.path("aliquotaIva"));
            if (taxable == null) { margine.righeEscluse++; ordinario.righeEscluse++; continue; }
            if (confirmed && (nature.toUpperCase(Locale.ROOT).startsWith("N1")
                    || nature.toUpperCase(Locale.ROOT).startsWith("N4"))
                    && Set.of("ESENTE", "FUORI_CAMPO", "NON_IMPONIBILE").contains(treatment)) {
                // Le nature manuali, una volta verificate, restano fisse e non vengono
                // riclassificate automaticamente né come margine né come IVA ordinaria.
                BigDecimal signedBase = taxable.multiply(sign);
                aggiungiBaseScenario(margine, direction, signedBase);
                aggiungiBaseScenario(ordinario, direction, signedBase);
                margine.righeIncluse++;
                ordinario.righeIncluse++;
                documentIncludedMargin = true;
                documentIncludedOrdinary = true;
                continue;
            }
            BigDecimal gross = taxable.add(nvl(tax)).multiply(sign);
            if (marginSelected) {
                aggiungiBaseScenario(margine, direction, taxable.multiply(sign));
                aggiungiMovimentoScenario(margine, direction, gross, rate);
                margine.righeIncluse++;
                documentIncludedMargin = true;
                // N5 e classificazioni margine già confermate restano nel metodo globale
                // anche nello scenario alternativo dei non-N5 ordinari.
                if (!pending || "N5".equalsIgnoreCase(nature)) {
                    aggiungiBaseScenario(ordinario, direction, taxable.multiply(sign));
                    aggiungiMovimentoScenario(ordinario, direction, gross, rate);
                    ordinario.righeIncluse++;
                    documentIncludedOrdinary = true;
                }
            }
            if (ordinarySelected) {
                ScenarioAccumulator target = ordinario;
                aggiungiBaseScenario(target, direction, taxable.multiply(sign));
                BigDecimal effectiveTax = tax;
                if (effectiveTax == null && rate != null && rate.signum() > 0 && nature.isBlank()) {
                    effectiveTax = money(taxable.multiply(rate).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP));
                }
                BigDecimal pct = confirmed ? dec(saved.path("percentualeDetraibilita")) : null;
                if (confirmed && "ACQUISTO".equals(direction) && pct != null) {
                    target.baseAcquistiConDetraibilita = target.baseAcquistiConDetraibilita.add(taxable.abs());
                    target.baseAcquistiDetraibilePonderata = target.baseAcquistiDetraibilePonderata
                        .add(taxable.abs().multiply(pct).divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP));
                }
                if ((nature.isBlank() || nature.startsWith("N6")) && effectiveTax != null) {
                    BigDecimal signedTax = effectiveTax.multiply(sign);
                    if ("VENDITA".equals(direction)) target.ivaDebitoOrdinaria = target.ivaDebitoOrdinaria.add(signedTax);
                    else target.ivaCreditoMassimo = target.ivaCreditoMassimo.add(signedTax);
                    if (confirmed) {
                        if ("VENDITA".equals(direction)) margine.ivaDebitoOrdinaria = margine.ivaDebitoOrdinaria.add(signedTax);
                        else margine.ivaCreditoMassimo = margine.ivaCreditoMassimo.add(signedTax);
                    }
                }
                target.righeIncluse++;
                documentIncludedOrdinary = true;
                if (confirmed) {
                    aggiungiBaseScenario(margine, direction, taxable.multiply(sign));
                    margine.righeIncluse++;
                    documentIncludedMargin = true;
                }
            }
            if (!marginSelected && !ordinarySelected) {
                margine.righeEscluse++;
                ordinario.righeEscluse++;
            }
        }
        if (documentIncludedMargin) margine.documentiInclusi++;
        if (documentIncludedOrdinary) ordinario.documentiInclusi++;
    }

    private void aggiungiBaseScenario(ScenarioAccumulator target, String direction, BigDecimal taxable) {
        if ("ACQUISTO".equals(direction)) target.imponibileAcquistiScenario = target.imponibileAcquistiScenario.add(taxable);
        else target.imponibileVenditeScenario = target.imponibileVenditeScenario.add(taxable);
    }

    private void aggiungiMovimentoScenario(ScenarioAccumulator target, String direction, BigDecimal gross, BigDecimal rate) {
        if ("ACQUISTO".equals(direction)) target.acquistiMargine = target.acquistiMargine.add(gross);
        else {
            target.venditeMargine = target.venditeMargine.add(gross);
            if (rate != null && rate.signum() > 0) target.venditeMarginePerAliquota.merge(rate, gross, BigDecimal::add);
        }
    }

    private BigDecimal calcolaIvaMargineScenario(ScenarioAccumulator scenario, BigDecimal riporto) {
        BigDecimal netto = scenario.venditeMargine.subtract(scenario.acquistiMargine).subtract(riporto);
        if (netto.signum() <= 0 || scenario.venditeMarginePerAliquota.isEmpty()) return ZERO;
        BigDecimal total = scenario.venditeMarginePerAliquota.values().stream().reduce(ZERO, BigDecimal::add);
        if (total.signum() <= 0) return ZERO;
        BigDecimal allocated = ZERO, iva = ZERO;
        List<Map.Entry<BigDecimal, BigDecimal>> entries = new ArrayList<>(scenario.venditeMarginePerAliquota.entrySet());
        for (int i = 0; i < entries.size(); i++) {
            Map.Entry<BigDecimal, BigDecimal> entry = entries.get(i);
            BigDecimal quota = i == entries.size() - 1 ? netto.subtract(allocated)
                : netto.multiply(entry.getValue()).divide(total, 2, RoundingMode.HALF_UP);
            if (i < entries.size() - 1) allocated = allocated.add(quota);
            iva = iva.add(money(quota.multiply(entry.getKey())
                .divide(new BigDecimal("100").add(entry.getKey()), 2, RoundingMode.HALF_UP)));
        }
        return money(iva);
    }

    private Map<String, Object> creaScenariStimati(ScenarioAccumulator margine, ScenarioAccumulator ordinario,
            BigDecimal riporto, BigDecimal creditoPrecedente,
            BigDecimal imponibileAcquistiXml, BigDecimal imponibileVenditeXml) {
        BigDecimal margineLordo = money(margine.venditeMargine.subtract(margine.acquistiMargine));
        BigDecimal margineCompensato = money(margineLordo.subtract(riporto));
        BigDecimal ivaMargine = calcolaIvaMargineScenario(margine, riporto);
        BigDecimal ivaMargineOrdinario = calcolaIvaMargineScenario(ordinario, riporto);
        BigDecimal margineLordoOrdinario = money(ordinario.venditeMargine.subtract(ordinario.acquistiMargine));
        BigDecimal margineDopoRiportoOrdinario = money(margineLordoOrdinario.subtract(riporto));
        BigDecimal riportoFinaleOrdinario = margineDopoRiportoOrdinario.signum() < 0
            ? margineDopoRiportoOrdinario.abs() : ZERO;
        BigDecimal saldoMargine = money(margine.ivaDebitoOrdinaria.subtract(margine.ivaCreditoMassimo)
            .add(ivaMargine).subtract(creditoPrecedente));
        BigDecimal creditoOrdinario100 = money(ordinario.ivaCreditoMassimo);
        BigDecimal saldoOrdinario0 = money(ordinario.ivaDebitoOrdinaria.add(ivaMargineOrdinario).subtract(creditoPrecedente));
        BigDecimal saldoOrdinario100 = money(ordinario.ivaDebitoOrdinaria.subtract(creditoOrdinario100)
            .add(ivaMargineOrdinario).subtract(creditoPrecedente));
        Map<String, Object> margin = new LinkedHashMap<>();
        margin.put("scenarioStimato", true);
        margin.put("saldoScenarioMargineStimato", saldoMargine);
        margin.put("imponibileAcquistiIncluso", money(margine.imponibileAcquistiScenario));
        margin.put("imponibileVenditeIncluso", money(margine.imponibileVenditeScenario));
        margin.put("imponibileAcquistiEscluso", money(imponibileAcquistiXml.subtract(margine.imponibileAcquistiScenario)));
        margin.put("imponibileVenditeEscluso", money(imponibileVenditeXml.subtract(margine.imponibileVenditeScenario)));
        margin.put("documentiInclusi", margine.documentiInclusi);
        margin.put("righeIncluse", margine.righeIncluse);
        margin.put("righeEscluse", margine.righeEscluse);
        margin.put("imponibileAcquistiScenario", money(margine.imponibileAcquistiScenario));
        margin.put("imponibileVenditeScenario", money(margine.imponibileVenditeScenario));
        margin.put("acquistiLordi", money(margine.acquistiMargine));
        margin.put("venditeLorde", money(margine.venditeMargine));
        margin.put("ivaDebitoOrdinariaConfermata", money(margine.ivaDebitoOrdinaria));
        margin.put("ivaCreditoOrdinariaConfermata", money(margine.ivaCreditoMassimo));
        margin.put("marginePrimaDelRiporto", margineLordo);
        margin.put("riportoNegativoIniziale", money(riporto));
        margin.put("margineDopoRiporto", margineCompensato.max(ZERO));
        margin.put("riportoNegativoFinale", margineCompensato.signum() < 0 ? margineCompensato.abs() : ZERO);
        margin.put("ivaStimataSulMargine", money(ivaMargine));
        margin.put("creditoIvaPrecedente", money(creditoPrecedente));
        margin.put("saldoStimatoDopoCredito", saldoMargine);
        margin.put("ipotesi", "Scenario ipotetico: tutti i documenti non confermati non-N5 sono trattati come potenzialmente ammissibili al margine; N5 resta nel metodo globale. Non sostituisce la verifica di veicolo, provenienza, note, spese e presupposti.");
        Map<String, Object> ordinary = new LinkedHashMap<>();
        BigDecimal percentualeScelta = ordinario.baseAcquistiConDetraibilita.signum() == 0 ? null
            : ordinario.baseAcquistiDetraibilePonderata.multiply(new BigDecimal("100"))
                .divide(ordinario.baseAcquistiConDetraibilita, 2, RoundingMode.HALF_UP);
        ordinary.put("scenarioStimato", true);
        ordinary.put("saldoScenarioOrdinarioStimato0", saldoOrdinario0);
        ordinary.put("saldoScenarioOrdinarioStimato100", saldoOrdinario100);
        ordinary.put("percentualeDetraibilitaScelta", percentualeScelta);
        ordinary.put("imponibileAcquistiIncluso", money(ordinario.imponibileAcquistiScenario));
        ordinary.put("imponibileVenditeIncluso", money(ordinario.imponibileVenditeScenario));
        ordinary.put("imponibileAcquistiEscluso", money(imponibileAcquistiXml.subtract(ordinario.imponibileAcquistiScenario)));
        ordinary.put("imponibileVenditeEscluso", money(imponibileVenditeXml.subtract(ordinario.imponibileVenditeScenario)));
        ordinary.put("documentiInclusi", ordinario.documentiInclusi);
        ordinary.put("righeIncluse", ordinario.righeIncluse);
        ordinary.put("righeEscluse", ordinario.righeEscluse);
        ordinary.put("imponibileAcquistiScenario", money(ordinario.imponibileAcquistiScenario));
        ordinary.put("imponibileVenditeScenario", money(ordinario.imponibileVenditeScenario));
        ordinary.put("acquistiLordiMargineFisso", money(ordinario.acquistiMargine));
        ordinary.put("venditeLordeMargineFisso", money(ordinario.venditeMargine));
        ordinary.put("marginePrimaDelRiporto", margineLordoOrdinario);
        ordinary.put("riportoNegativoIniziale", money(riporto));
        ordinary.put("margineDopoRiporto", margineDopoRiportoOrdinario.max(ZERO));
        ordinary.put("riportoNegativoFinale", money(riportoFinaleOrdinario));
        ordinary.put("ivaDebitoStimata", money(ordinario.ivaDebitoOrdinaria));
        ordinary.put("ivaCreditoStimata0", ZERO);
        ordinary.put("ivaCreditoStimata100", creditoOrdinario100);
        ordinary.put("ivaDebitoOrdinariaStimata", money(ordinario.ivaDebitoOrdinaria));
        ordinary.put("acquistiLordiMargine", money(ordinario.acquistiMargine));
        ordinary.put("venditeLordeMargine", money(ordinario.venditeMargine));
        ordinary.put("ivaCreditoMassimaStimata", creditoOrdinario100);
        ordinary.put("ivaMargineN5EConfermati", ivaMargineOrdinario);
        ordinary.put("detraibilitaAcquistiAssunta", "Sono mostrati due estremi alternativi 0% e 100% teorico; percentuale effettiva da scegliere e documentare per singola riga.");
        ordinary.put("creditoIvaPrecedente", money(creditoPrecedente));
        ordinary.put("saldoStimatoDopoCredito0", saldoOrdinario0);
        ordinary.put("saldoStimatoDopoCredito100", saldoOrdinario100);
        ordinary.put("saldoStimatoDopoCredito", saldoOrdinario100);
        ordinary.put("ipotesi", "Scenario ipotetico: i non-N5 non confermati con aliquota e Natura assente sono trattati come ordinari; acquisti al 100% di detraibilità massima teorica. N5 resta nel metodo globale. Esenzioni, non imponibilità e fuori campo non generano IVA ordinaria.");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("soloStima", true);
        result.put("nonVincolante", true);
        result.put("saldoUfficialeDisponibile", false);
        result.put("alimentazioneLiquidazione", false);
        result.put("margine", margin);
        result.put("ordinario", ordinary);
        result.put("avvertenza", "Entrambi gli scenari sono simulazioni alternative non confermate. Non generano registrazioni, liquidazioni, saldi fiscali ufficiali o F24.");
        return result;
    }

    public Map<String, Object> anteprimaRianalisiSnapshot(LocalDate dal, LocalDate al) {
        return elaboraRianalisiSnapshot(dal, al, false);
    }

    @Transactional
    public Map<String, Object> rianalizzaSnapshot(LocalDate dal, LocalDate al) {
        return elaboraRianalisiSnapshot(dal, al, true);
    }

    private Map<String, Object> elaboraRianalisiSnapshot(LocalDate dal, LocalDate al, boolean persisti) {
        validaPeriodo(dal, al);
        int analizzati = 0, corretti = 0, invariati = 0, nonRianalizzabili = 0;
        int snapshotParserObsoleti = 0, snapshotRianalisiObsoleti = 0, snapshotObsoleti = 0, parserVersioniAggiornate = 0, versioniAggiornate = 0, differenzeReali = 0, rumoreTecnico = 0, hashDaAggiornare = 0;
        int quadratureCoerenti = 0, quadratureNonCoerenti = 0;
        Map<String, Integer> codiciAnomaliaAggregati = new TreeMap<>();
        Map<String, Integer> componentiNonCoerentiAggregati = new TreeMap<>();
        Map<String, Integer> gruppiIvaNonCoerentiAggregati = new TreeMap<>();
        Map<String, BigDecimal> primaImponibili = new TreeMap<>(), primaImposte = new TreeMap<>();
        Map<String, Integer> primaConteggi = new TreeMap<>();
        Map<String, BigDecimal> dopoImponibili = new TreeMap<>(), dopoImposte = new TreeMap<>();
        Map<String, Integer> dopoConteggi = new TreeMap<>();
        Pageable pageable = PageRequest.of(0, 25);
        Page<DocumentoAmministrativo> page;
        do {
            page = documenti.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(dal, al, pageable);
            for (DocumentoAmministrativo documento : page.getContent()) {
                if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) continue;
                analizzati++;
                ObjectNode root = snapshot(documento.getDatiEstratti());
                JsonNode fieldsNode = root.path("campiDocumento");
                if (!(fieldsNode instanceof ObjectNode fields)) { nonRianalizzabili++; continue; }
                boolean parserVersionChanged = fields.path("versioneParserIva").asInt(0) < 4;
                boolean snapshotVersionChanged = root.path("rianalisiSnapshotVersione").asInt(0) < 4;
                boolean versionChanged = parserVersionChanged || snapshotVersionChanged;
                if (parserVersionChanged) snapshotParserObsoleti++;
                if (snapshotVersionChanged) snapshotRianalisiObsoleti++;
                if (versionChanged) snapshotObsoleti++;

                JsonNode beni = fields.path("datiBeniServiziCompleti");
                JsonNode sourceSummaries = beni.path("DatiRiepilogo");
                if (sourceSummaries.isMissingNode() || sourceSummaries.isNull()) {
                    JsonNode originalXml = fields.path("xmlCompleto");
                    JsonNode body = originalXml.path("FatturaElettronicaBody");
                    if (body.isArray() && body.size() == 1) body = body.get(0);
                    sourceSummaries = body.path("DatiBeniServizi").path("DatiRiepilogo");
                }
                JsonNode sourceLines = beni.path("DettaglioLinee");
                if (sourceLines.isMissingNode() || sourceLines.isNull()) {
                    JsonNode originalXml = fields.path("xmlCompleto");
                    JsonNode body = originalXml.path("FatturaElettronicaBody");
                    if (body.isArray() && body.size() == 1) body = body.get(0);
                    sourceLines = body.path("DatiBeniServizi").path("DettaglioLinee");
                }
                if (sourceSummaries.isMissingNode() || sourceSummaries.isNull()
                        || sourceLines.isMissingNode() || sourceLines.isNull()) {
                    nonRianalizzabili++;
                    continue;
                }

                JsonNode current = root.path("riepiloghiIva");
                accumulaRiepiloghi(primaImponibili, primaImposte, primaConteggi, current);
                ArrayNode recovered = mapper.createArrayNode();
                if (sourceSummaries.isArray()) sourceSummaries.forEach(node -> recovered.add(normalizzaRiepilogo(node)));
                else recovered.add(normalizzaRiepilogo(sourceSummaries));
                ArrayNode normalizedLines = mapper.createArrayNode();
                if (sourceLines.isArray()) sourceLines.forEach(node -> normalizedLines.add(normalizzaDettaglioLinea(node)));
                else normalizedLines.add(normalizzaDettaglioLinea(sourceLines));
                if (recovered.isEmpty() || normalizedLines.isEmpty()) { nonRianalizzabili++; continue; }

                boolean rawValuesChanged = !Objects.equals(current.toString(), recovered.toString());
                boolean valuesChanged = !riepiloghiUguali(current, recovered);
                if (rawValuesChanged && !valuesChanged) rumoreTecnico++;
                if (valuesChanged) differenzeReali++;

                Map<String, Object> quadratura = quadraturaSnapshot(fields, recovered, normalizedLines);
                if (Boolean.TRUE.equals(quadratura.get("coerente"))) quadratureCoerenti++;
                else {
                    quadratureNonCoerenti++;
                    accumulaDiagnosticaQuadratura(quadratura, codiciAnomaliaAggregati,
                        componentiNonCoerentiAggregati, gruppiIvaNonCoerentiAggregati);
                }
                boolean qChanged = !quadraturaSnapshotUguale(fields.path("quadraturaIva"), quadratura);
                String hashRiepiloghi = hashRiepiloghiIva(recovered);
                boolean hashChanged = !hashRiepiloghi.equals(fields.path("hashRiepiloghiIva").asText(""))
                    || fields.path("versioneHashRiepiloghiIva").asInt(0) < 1;
                if (hashChanged) hashDaAggiornare++;

                if (valuesChanged || versionChanged || qChanged || hashChanged) {
                    if (persisti) {
                        root.set("riepiloghiIva", recovered);
                        fields.put("versioneParserIva", 4);
                        fields.put("conteggioRiepiloghiIva", recovered.size());
                        fields.put("conteggioRigheDettaglio", normalizedLines.size());
                        fields.set("quadraturaIva", mapper.valueToTree(quadratura));
                        fields.put("hashRiepiloghiIva", hashRiepiloghi);
                        fields.put("versioneHashRiepiloghiIva", 1);
                        root.put("rianalisiSnapshotVersione", 4);
                        root.put("rianalisiSnapshotIl", Instant.now().toString());
                        documento.setDatiEstratti(serializza(root));
                        documenti.save(documento);
                        if (versionChanged) versioniAggiornate++;
                        if (parserVersionChanged) parserVersioniAggiornate++;
                    }
                    corretti++;
                } else invariati++;
                accumulaRiepiloghi(dopoImponibili, dopoImposte, dopoConteggi, recovered);
            }
            if (page.hasNext()) pageable = page.nextPageable();
        } while (page.hasNext());
        Map<String, Object> esito = new LinkedHashMap<>();
        esito.put("analizzati", analizzati);
        esito.put("corretti", corretti);
        esito.put("invariati", invariati);
        esito.put("nonRianalizzabili", nonRianalizzabili);
        esito.put("periodoVuoto", analizzati == 0);
        esito.put("messaggio", analizzati == 0
            ? "Nessun documento con snapshot XML nel periodo selezionato: rianalisi completata senza modifiche."
            : nonRianalizzabili > 0
                ? "Rianalisi parziale: alcuni snapshot legacy non contengono DatiRiepilogo e DettaglioLinee sufficienti."
                : differenzeReali > 0
                    ? "Rianalisi completata: sono presenti differenze sostanziali tra snapshot e XML sorgente."
                    : snapshotParserObsoleti > 0 || snapshotRianalisiObsoleti > 0 || hashDaAggiornare > 0 || rumoreTecnico > 0
                        ? "Rianalisi completata: aggiornamento tecnico parser/fingerprint; nessuna differenza fiscale sostanziale rilevata."
                        : "Snapshot già allineati: nessuna modifica necessaria.");
        esito.put("anteprimaPrima", riepilogoRianalisi(primaImponibili, primaImposte, primaConteggi));
        esito.put("anteprimaDopo", riepilogoRianalisi(dopoImponibili, dopoImposte, dopoConteggi));
        esito.put("idempotente", true);
        esito.put("modalita", persisti ? "ESECUZIONE" : "ANTEPRIMA_NON_MUTANTE");
        esito.put("modifichePersistite", persisti && corretti > 0);
        esito.put("parserVersioneRichiesta", 4);
        esito.put("stale", persisti ? Math.max(0, snapshotObsoleti - versioniAggiornate) : snapshotObsoleti);
        esito.put("snapshotObsoleti", snapshotObsoleti);
        esito.put("snapshotParserObsoleti", snapshotParserObsoleti);
        esito.put("versioneRianalisiSnapshotObsoleta", snapshotRianalisiObsoleti);
        esito.put("versioniAggiornate", versioniAggiornate);
        esito.put("differenzeReali", differenzeReali);
        esito.put("differenze", differenzeReali);
        esito.put("rumoreTecnicoOrdinamentoFormatoDefault", rumoreTecnico);
        esito.put("rumoreTecnico", rumoreTecnico);
        esito.put("hashMancantiODiversi", hashDaAggiornare);
        esito.put("quadratureCoerenti", quadratureCoerenti);
        esito.put("quadratureNonCoerenti", quadratureNonCoerenti);
        esito.put("codiciAnomaliaAggregati", codiciAnomaliaAggregati);
        esito.put("componentiNonCoerentiAggregati", componentiNonCoerentiAggregati);
        esito.put("gruppiIvaNonCoerentiAggregati", gruppiIvaNonCoerentiAggregati);
        esito.put("diagnosticaSenzaDatiPersonali", true);
        esito.put("documentiDaAggiornare", corretti);
        esito.put("snapshotDaAggiornare", corretti);
        esito.put("aggiornamentiTecnici", Math.max(0, corretti - differenzeReali));
        esito.put("rianalizzati", persisti ? corretti : 0);
        esito.put("soloSnapshot", true);
        esito.put("nessunaDuplicazione", true);
        esito.put("nota", "Semantica: differenze/differenzeReali = variazioni sostanziali dei riepiloghi; rumoreTecnico = sola differenza di ordine/formato/default; snapshotObsoleti/stale = versioni parser o rianalisi da aggiornare; snapshotDaAggiornare = snapshot che richiedono riscrittura tecnica o semantica. Le metriche non sono sinonimi. Hash SHA-256 limitato ai riepiloghi IVA; nessun dato identificativo incluso. Non legge né modifica registrazioni, liquidazioni o contabilità.");
        return esito;
    }

    private void accumulaDiagnosticaQuadratura(Map<String, Object> quadratura,
            Map<String, Integer> codici, Map<String, Integer> componenti, Map<String, Integer> gruppi) {
        if (!Boolean.TRUE.equals(quadratura.get("coerenteRigheRiepiloghi")))
            componenti.merge("DETTAGLIO_LINEE_VS_RIEPILOGHI", 1, Integer::sum);
        if (!Boolean.TRUE.equals(quadratura.get("coerenteTotaleDocumento")))
            componenti.merge("TOTALE_DOCUMENTO_VS_COMPONENTI", 1, Integer::sum);
        Object rawGroups = quadratura.get("gruppi");
        if (rawGroups instanceof List<?> rows) {
            for (Object raw : rows) {
                if (raw instanceof Map<?, ?> row && Boolean.FALSE.equals(row.get("coerente"))) {
                    String key = Objects.toString(row.get("chiave"), "GRUPPO_IVA_NON_CLASSIFICATO");
                    gruppi.merge(key, 1, Integer::sum);
                }
            }
        }
        Object rawAnomalies = quadratura.get("anomalie");
        if (rawAnomalies instanceof List<?> rows) {
            for (Object raw : rows) {
                String message = Objects.toString(raw, "").toUpperCase(Locale.ROOT);
                String code;
                if (message.contains("NATURA N1")) code = "NATURA_N1_ALIQUOTA_INCOMPATIBILE";
                else if (message.contains("DETTAGLIOLINEE SENZA PREZZOTOTALE")) code = "DETTAGLIO_PREZZOTOTALE_ASSENTE";
                else if (message.contains("DATIRIEPILOGO INCOMPLETO")) code = "RIEPILOGO_CAMPI_INCOMPLETI";
                else if (message.contains("IMPORTOBOLLO")) code = "BOLLO_NON_NUMERICO";
                else if (message.contains("DATICASSAPREVIDENZIALE DUPLICATO")) code = "CASSA_PREVIDENZIALE_DUPLICATA";
                else if (message.contains("DATICASSAPREVIDENZIALE INCOMPLETO") || message.contains("IMPORTOCONTRIBUTOCASSA")) code = "CASSA_PREVIDENZIALE_NON_ATTRIBUIBILE";
                else if (message.contains("AMBIGUA SULLE COMPONENTI")) code = "TOTALE_COMPONENTI_AMBIGUE";
                else if (message.contains("IMPORTOTOTALEDOCUMENTO NON RICONCILIATO")) code = "TOTALE_DOCUMENTO_NON_RICONCILIATO";
                else code = "QUADRATURA_ANOMALIA_NON_CLASSIFICATA";
                codici.merge(code, 1, Integer::sum);
            }
        }
    }

    private boolean riepiloghiUguali(JsonNode current, JsonNode recovered) {
        if (!current.isArray() || !recovered.isArray() || current.size() != recovered.size()) return false;
        List<String> left = new ArrayList<>(), right = new ArrayList<>();
        current.forEach(node -> left.add(firmaRiepilogo(node)));
        recovered.forEach(node -> right.add(firmaRiepilogo(node)));
        Collections.sort(left);
        Collections.sort(right);
        return left.equals(right);
    }

    private String firmaRiepilogo(JsonNode row) {
        String[] fields = {"aliquotaIva", "natura", "imponibile", "imposta", "speseAccessorie",
            "arrotondamento", "esigibilitaIva", "riferimentoNormativo"};
        List<String> values = new ArrayList<>();
        for (String field : fields) {
            String value = row.path(field).isMissingNode() || row.path(field).isNull()
                ? "" : row.path(field).asText("").trim();
            if (Set.of("aliquotaIva", "imponibile", "imposta", "speseAccessorie", "arrotondamento").contains(field)) {
                BigDecimal number = decTesto(value);
                values.add(number == null ? "" : number.stripTrailingZeros().toPlainString());
            } else if ("riferimentoNormativo".equals(field)) {
                values.add(value.replaceAll("\\s+", " ").toUpperCase(Locale.ROOT));
            } else {
                values.add(value.toUpperCase(Locale.ROOT));
            }
        }
        return String.join("\u001f", values);
    }

    private String hashRiepiloghiIva(JsonNode rows) {
        try {
            List<String> signatures = new ArrayList<>();
            if (rows != null && rows.isArray()) rows.forEach(row -> signatures.add(firmaRiepilogo(row)));
            Collections.sort(signatures);
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(String.join("\n", signatures).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 non disponibile", e);
        }
    }

    private BigDecimal decTesto(String value) {
        if (value == null || value.isBlank()) return null;
        try { return new BigDecimal(value.trim().replace(',', '.')); }
        catch (NumberFormatException ignored) { return null; }
    }

    private ObjectNode normalizzaDettaglioLinea(JsonNode source) {
        ObjectNode row = mapper.createObjectNode();
        copiaTesto(source, row, "NumeroLinea", "numero");
        copiaTesto(source, row, "Quantita", "quantita");
        copiaTesto(source, row, "PrezzoUnitario", "prezzoUnitario");
        copiaTesto(source, row, "PrezzoTotale", "prezzoTotale");
        copiaTesto(source, row, "AliquotaIVA", "aliquotaIva");
        copiaTesto(source, row, "Natura", "natura");
        copiaTesto(source, row, "TipoCessionePrestazione", "tipoCessionePrestazione");
        copiaTesto(source, row, "RiferimentoAmministrazione", "riferimentoAmministrazione");
        row.set("dettaglioXmlOriginale", source.deepCopy());
        JsonNode discounts = source.path("ScontoMaggiorazione");
        if (!discounts.isMissingNode()) row.set("scontiMaggiorazioni", discounts.deepCopy());
        return row;
    }

    private Map<String, Object> quadraturaSnapshot(JsonNode fields, JsonNode summaries, JsonNode lines) {
        BigDecimal tolerance = new BigDecimal("0.02");
        Map<String, BigDecimal> lineTotals = new TreeMap<>(), summaryTotals = new TreeMap<>(), expenses = new TreeMap<>();
        List<String> anomalies = new ArrayList<>();
        boolean linesComplete = lines.isArray() && !lines.isEmpty();
        for (JsonNode line : lines) {
            String key = chiaveIvaSnapshot(line.path("aliquotaIva").asText(null), line.path("natura").asText(null));
            BigDecimal amount = dec(line.path("prezzoTotale"));
            if (amount == null) { linesComplete = false; anomalies.add("DettaglioLinee senza PrezzoTotale: nessuna ricostruzione da PrezzoUnitario × Quantita."); }
            else lineTotals.merge(key, amount, BigDecimal::add);
        }
        BigDecimal taxable = ZERO, tax = ZERO, rounding = ZERO;
        for (JsonNode row : summaries) {
            String key = chiaveIvaSnapshot(row.path("aliquotaIva").asText(null), row.path("natura").asText(null));
            BigDecimal summaryRate = dec(row.path("aliquotaIva"));
            if (row.path("natura").asText("").toUpperCase(Locale.ROOT).startsWith("N1")
                    && summaryRate != null && summaryRate.signum() > 0) {
                linesComplete = false;
                anomalies.add("Natura N1 con AliquotaIVA positiva: codice Natura e aliquota incompatibili.");
            }
            BigDecimal base = dec(row.path("imponibile")), vat = dec(row.path("imposta"));
            if (base == null || vat == null) { linesComplete = false; anomalies.add("DatiRiepilogo incompleto."); continue; }
            taxable = taxable.add(base); tax = tax.add(vat);
            BigDecimal expense = dec(row.path("speseAccessorie"));
            BigDecimal roundingRow = dec(row.path("arrotondamento"));
            if (expense != null) expenses.merge(key, expense, BigDecimal::add);
            if (roundingRow != null) rounding = rounding.add(roundingRow);
            summaryTotals.merge(key, base, BigDecimal::add);
        }
        JsonNode general = fields.path("datiGeneraliCompleti").path("DatiGeneraliDocumento");
        int anomaliesBeforeCassa = anomalies.size();
        List<Map<String, Object>> cassaComponents = estraiCasseSnapshot(general.path("DatiCassaPrevidenziale"), anomalies);
        Map<String, BigDecimal> cassaByGroup = new TreeMap<>();
        BigDecimal cassa = ZERO;
        boolean cassaComplete = anomalies.size() == anomaliesBeforeCassa;
        Set<String> cassaSignatures = new HashSet<>();
        for (Map<String, Object> component : cassaComponents) {
            String key = Objects.toString(component.get("chiaveAliquotaNatura"), "");
            BigDecimal amount = (BigDecimal) component.get("importo");
            if (!cassaSignatures.add(key + "|" + amount.toPlainString())) {
                cassaComplete = false;
                anomalies.add("DatiCassaPrevidenziale duplicato: componente identica ripetuta; attribuzione bloccata.");
                continue;
            }
            cassa = cassa.add(amount);
            cassaByGroup.merge(key, amount, BigDecimal::add);
        }
        if (!cassaComplete) linesComplete = false;
        Set<String> keys = new TreeSet<>();
        keys.addAll(lineTotals.keySet());
        keys.addAll(summaryTotals.keySet());
        keys.addAll(cassaByGroup.keySet());
        List<Map<String, Object>> groups = new ArrayList<>();
        boolean linesOk = linesComplete;
        for (String key : keys) {
            BigDecimal detail = lineTotals.getOrDefault(key, ZERO);
            BigDecimal extra = expenses.getOrDefault(key, ZERO);
            BigDecimal cassaGroup = cassaByGroup.getOrDefault(key, ZERO);
            BigDecimal summary = summaryTotals.getOrDefault(key, ZERO);
            BigDecimal deltaWithout = detail.subtract(summary);
            BigDecimal deltaWithExpenses = detail.add(extra).subtract(summary);
            BigDecimal deltaWithCassa = detail.add(extra).add(cassaGroup).subtract(summary);
            boolean expenseIncluded = deltaWithout.abs().compareTo(tolerance) <= 0;
            boolean expenseAddedToSummary = !expenseIncluded && extra.signum() != 0
                && deltaWithExpenses.abs().compareTo(tolerance) <= 0;
            boolean cassaAddedToSummary = !expenseIncluded && !expenseAddedToSummary
                && cassaGroup.signum() != 0 && deltaWithCassa.abs().compareTo(tolerance) <= 0;
            boolean groupOk = expenseIncluded || expenseAddedToSummary || cassaAddedToSummary;
            BigDecimal delta = expenseIncluded ? deltaWithout
                : expenseAddedToSummary ? deltaWithExpenses : deltaWithCassa;
            List<Map<String,Object>> detailEvidence = new ArrayList<>();
            for (JsonNode line : lines) {
                String lineKey = chiaveIvaSnapshot(line.path("aliquotaIva").asText(null), line.path("natura").asText(null));
                if (!key.equals(lineKey)) continue;
                Map<String,Object> evidence = new LinkedHashMap<>();
                evidence.put("numeroLinea", line.path("numero").asText(null));
                evidence.put("prezzoTotale", dec(line.path("prezzoTotale")));
                evidence.put("scontiMaggiorazioni", line.path("scontiMaggiorazioni").isMissingNode()
                    ? null : line.path("scontiMaggiorazioni").deepCopy());
                detailEvidence.add(evidence);
            }
            List<Map<String,Object>> summaryEvidence = new ArrayList<>();
            for (JsonNode row : summaries) {
                String rowKey = chiaveIvaSnapshot(row.path("aliquotaIva").asText(null), row.path("natura").asText(null));
                if (!key.equals(rowKey)) continue;
                Map<String,Object> evidence = new LinkedHashMap<>();
                evidence.put("speseAccessorie", dec(row.path("speseAccessorie")));
                evidence.put("arrotondamento", dec(row.path("arrotondamento")));
                summaryEvidence.add(evidence);
            }
            Map<String,Object> group = new LinkedHashMap<>();
            group.put("chiave", key);
            group.put("dettaglioLinee", detail);
            group.put("speseAccessorie", extra);
            group.put("speseAccessorieGiaIncluseNelleRighe", expenseIncluded);
            group.put("speseAccessorieAggiunteAlRiepilogo", expenseAddedToSummary);
            group.put("cassaPrevidenzialeEsplicita", cassaGroup);
            group.put("cassaPrevidenzialeGiaInclusaNelleRighe", expenseIncluded || expenseAddedToSummary);
            group.put("cassaPrevidenzialeDaAggiungere", cassaAddedToSummary ? cassaGroup : ZERO);
            group.put("imponibileRiepilogo", summary);
            group.put("differenzaPrimaDelleSpeseAccessorie", deltaWithout);
            group.put("differenza", delta);
            group.put("coerente", groupOk && cassaComplete);
            group.put("dettaglioLineeComponenti", detailEvidence);
            group.put("componentiRiepilogo", summaryEvidence);
            groups.add(group);
            if (!groupOk) linesOk = false;
        }
        BigDecimal bollo = sommaJsonComponent(general.path("DatiBollo"), "ImportoBollo");
        boolean bolloCompleto = bollo != null;
        if (bollo == null) { anomalies.add("ImportoBollo non numerico."); bollo = ZERO; }
        BigDecimal declared = dec(fields.path("importoTotaleDocumento"));
        BigDecimal baseTotal = taxable.add(tax).add(rounding);
        List<Map<String, Object>> candidates = new ArrayList<>();
        if (declared != null && bolloCompleto) {
            boolean[] bolloOptions = bollo.signum() == 0 ? new boolean[]{false} : new boolean[]{false, true};
            for (boolean addBollo : bolloOptions) {
                BigDecimal candidate = baseTotal.add(addBollo ? bollo : ZERO);
                if (candidate.subtract(declared).abs().compareTo(tolerance) <= 0)
                    candidates.add(Map.of("totale", candidate, "bolloAggiunto", addBollo, "cassaAggiunta", false));
            }
        }
        boolean totalOk = candidates.size() == 1;
        BigDecimal calculated = candidates.size() == 1 ? (BigDecimal) candidates.get(0).get("totale") : baseTotal;
        BigDecimal totalDelta = declared == null ? null : calculated.subtract(declared);
        if (!totalOk) anomalies.add(candidates.size() > 1
            ? "Quadratura totale ambigua sulle componenti bollo/cassa."
            : "ImportoTotaleDocumento non riconciliato con imponibili, imposte, arrotondamenti, bollo e cassa espliciti.");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("versione", 4);
        result.put("numeroRiepiloghi", summaries.size());
        result.put("numeroRigheDettaglio", lines.size());
        result.put("imponibileRiepiloghi", taxable);
        result.put("impostaRiepiloghi", tax);
        result.put("arrotondamentoRiepiloghi", rounding);
        result.put("bolloEsplicito", bollo);
        result.put("cassaEsplicita", cassa);
        result.put("componentiCassaPrevidenziale", cassaComponents);
        result.put("cassaPrevidenzialeAttribuzioneCompleta", cassaComplete);
        result.put("totaleCalcolato", calculated);
        result.put("totaleDichiarato", declared == null ? ZERO : declared);
        result.put("differenzaTotale", totalDelta == null ? ZERO : totalDelta);
        result.put("gruppi", groups);
        result.put("tolleranza", tolerance);
        result.put("coerenteRigheRiepiloghi", linesOk);
        result.put("coerenteTotaleDocumento", totalOk);
        result.put("coerente", linesOk && totalOk);
        result.put("statoQuadratura", linesOk && totalOk ? "COERENTE" : "NON_COHERENTE");
        result.put("statoRianalisi", linesComplete ? "ANALIZZABILE" : "NON_RIANALIZZABILE");
        result.put("tolleranzaDocumentata", "0,02 EUR assoluti per gruppo IVA e totale documento.");
        JsonNode generalDiscounts = general.path("ScontoMaggiorazione");
        result.put("scontiMaggiorazioniDocumento", generalDiscounts.isMissingNode()
            ? List.of() : generalDiscounts.deepCopy());
        result.put("componentiRiepilogo", summaries.deepCopy());
        result.put("anomalie", anomalies);
        result.put("motivo", anomalies.isEmpty() ? "Quadratura XML coerente entro 0,02 EUR." : String.join(" ", anomalies));
        return result;
    }

    private List<Map<String, Object>> estraiCasseSnapshot(JsonNode source, List<String> anomalies) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (source == null || source.isMissingNode() || source.isNull()) return result;
        Iterable<JsonNode> blocks = source.isArray() ? source : List.of(source);
        for (JsonNode block : blocks) {
            BigDecimal amount = dec(block.path("ImportoContributoCassa"));
            BigDecimal rate = dec(block.path("AliquotaIVA"));
            String nature = block.path("Natura").asText("");
            if (amount == null || rate == null || (rate.signum() == 0 && nature.isBlank())) {
                anomalies.add("DatiCassaPrevidenziale incompleto: importo/aliquota assenti o Natura mancante con aliquota zero; attribuzione bloccata.");
                continue;
            }
            String key = chiaveIvaSnapshot(rate.toPlainString(), nature);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("aliquotaIva", rate);
            item.put("natura", nature.trim().toUpperCase(Locale.ROOT));
            item.put("chiaveAliquotaNatura", key);
            item.put("importo", amount);
            result.add(item);
        }
        return result;
    }

    private BigDecimal sommaJsonComponent(JsonNode parent, String amountField) {
        if (parent == null || parent.isMissingNode() || parent.isNull()) return ZERO;
        if (parent.isArray()) {
            BigDecimal sum = ZERO;
            for (JsonNode item : parent) {
                BigDecimal value = dec(item.path(amountField));
                if (value == null) return null;
                sum = sum.add(value);
            }
            return sum;
        }
        BigDecimal value = dec(parent.path(amountField));
        return value == null ? null : value;
    }

    private String chiaveIvaSnapshot(String rate, String nature) {
        BigDecimal parsed = decTesto(rate);
        return (parsed == null ? "ALIQUOTA_ASSENTE" : parsed.stripTrailingZeros().toPlainString()) + "|"
            + (nature == null || nature.isBlank() ? "NATURA_ASSENTE" : nature.trim().toUpperCase(Locale.ROOT));
    }

    private void accumulaRiepiloghi(Map<String, BigDecimal> imponibili, Map<String, BigDecimal> imposte,
            Map<String, Integer> conteggi, JsonNode rows) {
        if (!rows.isArray()) return;
        for (JsonNode row : rows) {
            String key = chiaveRiepilogoSnapshot(row);
            BigDecimal base = dec(row.path("imponibile"));
            BigDecimal tax = dec(row.path("imposta"));
            if (base != null) imponibili.merge(key, base, BigDecimal::add);
            if (tax != null) imposte.merge(key, tax, BigDecimal::add);
            conteggi.merge(key, 1, Integer::sum);
        }
    }

    private String chiaveRiepilogoSnapshot(JsonNode row) {
        return chiaveIvaSnapshot(row.path("aliquotaIva").asText(null), row.path("natura").asText(null))
            + "|ESIGIBILITA_" + (row.path("esigibilitaIva").asText("").isBlank()
                ? "ASSENTE" : row.path("esigibilitaIva").asText(""));
    }

    private Map<String, Object> riepilogoRianalisi(Map<String, BigDecimal> imponibili,
            Map<String, BigDecimal> imposte, Map<String, Integer> conteggi) {
        BigDecimal totalBase = imponibili.values().stream().reduce(ZERO, BigDecimal::add);
        BigDecimal totalTax = imposte.values().stream().reduce(ZERO, BigDecimal::add);
        return Map.of("imponibiliPerGruppo", imponibili, "impostePerGruppo", imposte,
            "riepiloghiPerGruppo", conteggi, "numeroRiepiloghi", conteggi.values().stream().mapToInt(Integer::intValue).sum(),
            "totaleImponibile", money(totalBase), "totaleImposta", money(totalTax),
            "totaleImponibilePiuImposta", money(totalBase.add(totalTax)));
    }

    private boolean quadraturaSnapshotUguale(JsonNode current, Map<String, Object> expected) {
        if (current == null || !current.isObject()) return false;
        String[] numeric = {"numeroRiepiloghi", "numeroRigheDettaglio", "imponibileRiepiloghi",
            "impostaRiepiloghi", "totaleCalcolato", "totaleDichiarato", "differenzaTotale"};
        for (String field : numeric) {
            Object value = expected.get(field);
            if (value instanceof Number || value instanceof BigDecimal) {
                BigDecimal a = dec(current.path(field));
                BigDecimal b = value instanceof BigDecimal bd ? bd : new BigDecimal(value.toString());
                if (a == null || a.compareTo(b) != 0) return false;
            }
        }
        return current.path("coerente").asBoolean(false) == Boolean.TRUE.equals(expected.get("coerente"))
            && current.path("coerenteRigheRiepiloghi").asBoolean(false) == Boolean.TRUE.equals(expected.get("coerenteRigheRiepiloghi"))
            && current.path("coerenteTotaleDocumento").asBoolean(false) == Boolean.TRUE.equals(expected.get("coerenteTotaleDocumento"));
    }

    /**
     * Riconcilia in modo lazy gli snapshot IVA legacy usando i dati XML canonici
     * già persistiti. Un aggiornamento tecnico è ammesso solo se i riepiloghi
     * correnti e quelli ricostruiti sono fiscalmente equivalenti.
     */
    private void riconciliaSnapshotLegacy(DocumentoAmministrativo documento) {
        ObjectNode root = snapshot(documento.getDatiEstratti());
        JsonNode fieldsNode = root.path("campiDocumento");
        if (!(fieldsNode instanceof ObjectNode fields)) return;

        JsonNode beni = childByLocalName(fields.path("datiBeniServiziCompleti"), "DatiBeniServizi");
        if (beni.isMissingNode()) beni = fields.path("datiBeniServiziCompleti");
        JsonNode sourceSummaries = childByLocalName(beni, "DatiRiepilogo");
        JsonNode sourceLines = childByLocalName(beni, "DettaglioLinee");
        if (sourceSummaries.isMissingNode() || sourceSummaries.isNull()
                || sourceLines.isMissingNode() || sourceLines.isNull()) {
            JsonNode originalXml = fields.path("xmlCompleto");
            JsonNode body = childByLocalName(originalXml, "FatturaElettronicaBody");
            if (body.isMissingNode()) body = originalXml;
            if (body.isArray() && body.size() == 1) body = body.get(0);
            JsonNode services = childByLocalName(body, "DatiBeniServizi");
            if (sourceSummaries.isMissingNode() || sourceSummaries.isNull())
                sourceSummaries = childByLocalName(services, "DatiRiepilogo");
            if (sourceLines.isMissingNode() || sourceLines.isNull())
                sourceLines = childByLocalName(services, "DettaglioLinee");
        }
        if (sourceSummaries.isMissingNode() || sourceSummaries.isNull()
                || sourceLines.isMissingNode() || sourceLines.isNull()) return;

        ArrayNode recovered = mapper.createArrayNode();
        if (sourceSummaries.isArray()) sourceSummaries.forEach(n -> recovered.add(normalizzaRiepilogo(n)));
        else if (sourceSummaries.isObject()) recovered.add(normalizzaRiepilogo(sourceSummaries));
        ArrayNode lines = mapper.createArrayNode();
        if (sourceLines.isArray()) sourceLines.forEach(n -> lines.add(normalizzaDettaglioLinea(n)));
        else if (sourceLines.isObject()) lines.add(normalizzaDettaglioLinea(sourceLines));
        if (recovered.isEmpty() || lines.isEmpty()) return;

        JsonNode current = root.path("riepiloghiIva");
        if (!riepiloghiUguali(current, recovered)) {
            String currentHash = hashRiepiloghiIva(current);
            String canonicalHash = hashRiepiloghiIva(recovered);
            int parserVersion = fields.path("versioneParserIva").asInt(0);
            int snapshotVersion = root.path("rianalisiSnapshotVersione").asInt(0);
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "ANALISI_IVA_DATI_MODIFICATI: i dati fiscali canonici sono cambiati dopo l'analisi. "
                    + "riepiloghiIva=" + current.size() + ", riepiloghiCanonici=" + recovered.size()
                    + ", hashSnapshot=" + currentHash + ", hashCanonico=" + canonicalHash
                    + ", versioneParser=" + parserVersion + ", versioneSnapshot=" + snapshotVersion
                    + ". Azione richiesta: rianalizzare il documento; nessun aggiornamento automatico è stato applicato.");
        }

        Map<String, Object> quadratura = quadraturaSnapshot(fields, recovered, lines);
        if (!Boolean.TRUE.equals(quadratura.get("coerente"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "ANALISI_IVA_NON_VALIDA: la ricostruzione dai dati XML canonici non supera la quadratura. Rianalizzare e verificare i dati fiscali originali.");
        }
        String hash = hashRiepiloghiIva(recovered);
        boolean stale = fields.path("versioneParserIva").asInt(0) < 4
            || root.path("rianalisiSnapshotVersione").asInt(0) < 4
            || fields.path("versioneHashRiepiloghiIva").asInt(0) < 1
            || !hash.equals(fields.path("hashRiepiloghiIva").asText(""))
            || !quadraturaSnapshotUguale(fields.path("quadraturaIva"), quadratura);
        if (!stale) return;

        root.set("riepiloghiIva", recovered);
        fields.put("versioneParserIva", 4);
        fields.put("conteggioRiepiloghiIva", recovered.size());
        fields.put("conteggioRigheDettaglio", lines.size());
        fields.set("quadraturaIva", mapper.valueToTree(quadratura));
        fields.put("hashRiepiloghiIva", hash);
        fields.put("versioneHashRiepiloghiIva", 1);
        root.put("rianalisiSnapshotVersione", 4);
        root.put("rianalisiSnapshotIl", Instant.now().toString());
        ObjectNode audit = root.with("auditRiconciliazioneLegacy");
        ArrayNode events = audit.withArray("eventi");
        ObjectNode event = mapper.createObjectNode();
        event.put("tipo", "RICONCILIAZIONE_LEGACY_IDEMPOTENTE");
        event.put("versioneParser", 4);
        event.put("hashRiepiloghi", hash);
        event.put("esito", "COERENTE");
        event.put("eseguitaIl", Instant.now().toString());
        events.add(event);
        documento.setDatiEstratti(serializza(root));
        documenti.save(documento);
    }

    private boolean quadraturaSnapshotOk(JsonNode root) {
        JsonNode fields = root.path("campiDocumento");
        return fields.path("versioneParserIva").asInt(0) >= 4
            && fields.path("quadraturaIva").path("coerente").asBoolean(false);
    }

    private JsonNode childByLocalName(JsonNode parent, String localName) {
        if (parent == null || !parent.isObject()) return com.fasterxml.jackson.databind.node.MissingNode.getInstance();
        JsonNode exact = parent.get(localName);
        if (exact != null) return exact;
        Iterator<Map.Entry<String, JsonNode>> fields = parent.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            String key = entry.getKey();
            int colon = key.lastIndexOf(':');
            String candidate = colon >= 0 ? key.substring(colon + 1) : key;
            if (localName.equals(candidate)) return entry.getValue();
        }
        return mapper.missingNode();
    }

    private ObjectNode normalizzaRiepilogo(JsonNode source) {
        ObjectNode row = mapper.createObjectNode();
        copiaTesto(source, row, "AliquotaIVA", "aliquotaIva");
        copiaTesto(source, row, "Natura", "natura");
        copiaTesto(source, row, "ImponibileImporto", "imponibile");
        copiaTesto(source, row, "Imposta", "imposta");
        copiaTesto(source, row, "SpeseAccessorie", "speseAccessorie");
        copiaTesto(source, row, "Arrotondamento", "arrotondamento");
        copiaTesto(source, row, "EsigibilitaIVA", "esigibilitaIva");
        copiaTesto(source, row, "RiferimentoNormativo", "riferimentoNormativo");
        return row;
    }

    private void copiaTesto(JsonNode source, ObjectNode target, String from, String to) {
        JsonNode value = childByLocalName(source, from);
        if (!value.isMissingNode() && !value.isNull()) target.set(to, value.deepCopy());
    }

    private void creaMovimentoMargine(List<MargineGlobaleSimulator.Movimento> out, DocumentoAmministrativo d,
                                      JsonNode row, String direction, String classification, LocalDate dal, LocalDate al) {
        String kind = classification;
        MargineGlobaleSimulator.TipoMovimento type = null;
        MargineGlobaleSimulator.TipoSpesa expense = null;
        boolean admitted = row.path("ammessaAlMargine").asBoolean(false);
        if ("ACQUISTO_VEICOLO_MARGINE".equals(kind)) type = MargineGlobaleSimulator.TipoMovimento.ACQUISTO_AUTO;
        else if ("VENDITA_VEICOLO_MARGINE".equals(kind)) type = MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO;
        else if ("SPESA_RIPARAZIONE_MARGINE".equals(kind)) { type = MargineGlobaleSimulator.TipoMovimento.SPESA_VEICOLO; expense = MargineGlobaleSimulator.TipoSpesa.RIPARAZIONE; }
        else if ("SPESA_ACCESSORIA_MARGINE".equals(kind)) { type = MargineGlobaleSimulator.TipoMovimento.SPESA_VEICOLO; expense = MargineGlobaleSimulator.TipoSpesa.ACCESSORIA; }
        else if (kind.startsWith("NOTA_CREDITO_")) type = "ACQUISTO".equals(direction)
            ? MargineGlobaleSimulator.TipoMovimento.NOTA_CREDITO_ACQUISTO : MargineGlobaleSimulator.TipoMovimento.NOTA_CREDITO_VENDITA;
        else if (kind.startsWith("NOTA_DEBITO_")) type = "ACQUISTO".equals(direction)
            ? MargineGlobaleSimulator.TipoMovimento.NOTA_DEBITO_ACQUISTO : MargineGlobaleSimulator.TipoMovimento.NOTA_DEBITO_VENDITA;
        if (type == null) return;
        // FatturaPA: SpeseAccessorie e Arrotondamento sono già componenti dell'ImponibileImporto; non sommarle una seconda volta.
        BigDecimal base = nvl(dec(row.path("imponibileConfermato")));
        BigDecimal tax = nvl(dec(row.path("impostaConfermata")));
        BigDecimal gross = base.add(tax);
        // Per riparazioni/accessorie inerenti al bene in margine l'art. 36, c. 4,
        // DL 41/1995 esclude la detrazione: il costo entra sempre al lordo IVA.
        BigDecimal rate = dec(row.path("aliquotaMargine"));
        if (rate == null) rate = dec(row.path("xmlOriginale").path("aliquotaIva"));
        String vehicle = row.path("veicoloId").asText("");
        String origin = row.path("documentoOrigineId").asText("");
        String party = d.getAnagrafica() == null ? "DOC-" + d.getId() : "ANAGRAFICA-" + d.getAnagrafica().getId();
        out.add(new MargineGlobaleSimulator.Movimento("DOC-" + d.getId() + "-R-" + row.path("numeroRiga").asInt(),
            d.getDataDocumento(), type,
            type == MargineGlobaleSimulator.TipoMovimento.SPESA_VEICOLO
                ? MargineGlobaleSimulator.FonteImporto.TOTALE_SPESA_LORDA
                : type.name().startsWith("NOTA_") ? MargineGlobaleSimulator.FonteImporto.IMPORTO_NOTA_LORDO
                : MargineGlobaleSimulator.FonteImporto.TOTALE_DOCUMENTO_LORDO,
            gross, rate, vehicle, origin, party, expense, admitted));
    }

    private MargineGlobaleSimulator.Richiesta richiestaSimulatore(LocalDate dal, LocalDate al, BigDecimal carry,
            List<MargineGlobaleSimulator.Movimento> movimenti) {
        var no = MargineGlobaleSimulator.Partitario.NESSUNO;
        var forn = MargineGlobaleSimulator.Partitario.FORNITORE;
        var cli = MargineGlobaleSimulator.Partitario.CLIENTE;
        var p = new MargineGlobaleSimulator.PianoConti(
            new MargineGlobaleSimulator.Conto("STG-STOCK", true, true, no),
            new MargineGlobaleSimulator.Conto("STG-FORN", true, true, forn),
            new MargineGlobaleSimulator.Conto("STG-CLI", true, true, cli),
            new MargineGlobaleSimulator.Conto("STG-RICAVI", true, true, no),
            new MargineGlobaleSimulator.Conto("STG-IVA", true, true, no),
            new MargineGlobaleSimulator.Conto("STG-RIP", true, true, no),
            new MargineGlobaleSimulator.Conto("STG-ACC", true, true, no),
            new MargineGlobaleSimulator.Conto("STG-ALTRI", true, true, no));
        int quarter = (dal.getMonthValue() - 1) / 3 + 1;
        return new MargineGlobaleSimulator.Richiesta(dal.getYear(), quarter, dal, al, carry, true, p, movimenti);
    }

    /**
     * Riallinea il riferimento tecnico della revisione al documento definitivo
     * appena costruito dalla bozza corrente. Non conferma né registra IVA.
     */
    @Transactional
    public void aggiornaRiferimentoAnalisi(Long documentoId) {
        DocumentoAmministrativo documento = documenti.findByIdForUpdate(documentoId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento non trovato."));
        ObjectNode root = snapshot(documento.getDatiEstratti());
        JsonNode riepiloghi = righeIvaDocumento(root);
        if (!riepiloghi.isArray() || riepiloghi.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "ANALISI_IVA_ASSENTE: il documento non contiene riepiloghi IVA analizzabili; verificare l'XML prima della conferma.");
        }
        JsonNode campiNode = root.path("campiDocumento");
        if (!(campiNode instanceof ObjectNode campi)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "ANALISI_IVA_NON_VALIDA: i campi XML non sono disponibili per aggiornare il riferimento di analisi.");
        }
        campi.put("versioneParserIva", 4);
        campi.put("hashRiepiloghiIva", hashRiepiloghiIva(riepiloghi));
        campi.put("versioneHashRiepiloghiIva", 1);
        root.put("rianalisiSnapshotVersione", 4);
        root.put("rianalisiSnapshotIl", Instant.now().toString());
        try {
            documento.setDatiEstratti(mapper.writeValueAsString(root));
        } catch (Exception e) {
            throw new IllegalStateException("Impossibile aggiornare il riferimento dell'analisi IVA.", e);
        }
        documenti.save(documento);
    }

    private JsonNode righeIvaDocumento(JsonNode root) {
        JsonNode xml = root.path("riepiloghiIva");
        if (xml.isArray() && !xml.isEmpty()) return xml;
        JsonNode manual = root.path("riepiloghiIvaManuali");
        return manual.isArray() ? manual : mapper.createArrayNode();
    }

    private String direzioneDocumento(DocumentoAmministrativo documento, JsonNode root) {
        for (String value : List.of(
                root.path("direzioneConfermata").asText(""),
                root.path("direzioneManuale").asText(""),
                root.path("campiDocumento").path("direzioneSuggerita").asText(""))) {
            if ("ACQUISTO".equalsIgnoreCase(value) || "VENDITA".equalsIgnoreCase(value)) {
                return value.toUpperCase(Locale.ROOT);
            }
        }
        // Per le fatture ordinarie la tipologia già riconosciuta in importazione
        // è una fonte certa della direzione. Le note credito/debito restano ambigue
        // se non esiste una direzione esplicita, perché possono riferirsi a entrambi i lati.
        return switch (documento.getTipo()) {
            case FATTURA_ACQUISTO -> "ACQUISTO";
            case FATTURA_VENDITA -> "VENDITA";
            default -> "DA_VERIFICARE";
        };
    }

    private boolean documentoFiscale(DocumentoAmministrativo.Tipo tipo) {
        return tipo == DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
            || tipo == DocumentoAmministrativo.Tipo.FATTURA_VENDITA
            || tipo == DocumentoAmministrativo.Tipo.NOTA_CREDITO
            || tipo == DocumentoAmministrativo.Tipo.NOTA_DEBITO;
    }

    private Map<String, Object> anteprimaDocumento(DocumentoAmministrativo d) {
        List<com.example.gestionale_auto.model.Auto> autos = autoRepository.findAll();
        Set<Long> autoIds = autos.stream().map(com.example.gestionale_auto.model.Auto::getId)
            .filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        ConfigurazioneIva configurazione = configurazioniIva.findById(1L).orElse(null);
        List<EsempioApprendimentoIva> esempiApprendimento = apprendimentoSupervisionato == null
            ? List.of() : apprendimentoSupervisionato.esempiRecenti();
        return anteprimaDocumento(d, autos, autoIds, caricaRegoleAttive(), configurazione, esempiApprendimento);
    }

    private Map<String, Object> anteprimaDocumento(DocumentoAmministrativo d, List<com.example.gestionale_auto.model.Auto> autos, Set<Long> autoIds,
            List<RegolaClassificazioneIva> regoleAttive, ConfigurazioneIva configurazione,
            List<EsempioApprendimentoIva> esempiApprendimento) {
        boolean snapshotAssente = d.getDatiEstratti() == null || d.getDatiEstratti().isBlank();
        ObjectNode root = snapshotAssente ? mapper.createObjectNode() : snapshot(d.getDatiEstratti());
        JsonNode riepiloghi = righeIvaDocumento(root);
        JsonNode revision = root.path("revisioneIva");
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal xmlTax = ZERO, expectedTax = ZERO;
        int n = 0;
        if (riepiloghi.isArray()) for (JsonNode original : riepiloghi) {
            n++;
            BigDecimal taxable = dec(original.path("imponibile"));
            BigDecimal tax = dec(original.path("imposta"));
            BigDecimal rate = dec(original.path("aliquotaIva"));
            BigDecimal expected = calcolaImposta(taxable, rate, original.path("natura").asText(null));
            BigDecimal delta = expected == null || tax == null ? null : money(tax.subtract(expected));
            if (tax != null) xmlTax = xmlTax.add(tax);
            if (expected != null) expectedTax = expectedTax.add(expected);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("numeroRiga", n); row.put("aliquotaIvaXml", rate); row.put("naturaXml", original.path("natura").asText(null));
            row.put("esigibilitaIvaXml", original.path("esigibilitaIva").asText(null));
            row.put("imponibileXml", taxable); row.put("impostaXml", tax); row.put("impostaAttesa", expected);
            row.put("differenzaImposta", delta); row.put("speseAccessorieXml", dec(original.path("speseAccessorie")));
            row.put("arrotondamentoXml", dec(original.path("arrotondamento")));
            row.put("riferimentoNormativo", original.path("riferimentoNormativo").asText(null));
            row.put("classificazioneSuggerita", classificaNatura(original.path("natura").asText(null), rate));
            String descrizioniDettaglio = descrizioniDettaglioPerRiepilogo(root, original);
            String categoriaEconomica = ClassificazioneEconomicaPreview.categoria(
                original.path("natura").asText(null), descrizioniDettaglio);
            String tipoXml = root.path("campiDocumento").path("tipoDocumento").asText(
                root.path("tipoDocumentoXmlManuale").asText(root.path("tipoDocumentoXml").asText("")));
            row.put("categoriaEconomicaSuggerita", categoriaEconomica);
            row.put("certezzaCategoriaEconomica", ClassificazioneEconomicaPreview.certezza(categoriaEconomica, descrizioniDettaglio));
            row.put("tipologiaSpecialeDocumento", ClassificazioneEconomicaPreview.tipologiaSpeciale(
                tipoXml, original.path("natura").asText(null)));
            JsonNode confirmedRow = revision.path("righe").path(n - 1);
            row.put("trattamentoConfermato", confirmedRow.path("trattamento").asText(null));
            row.put("classificazioneConfermata", confirmedRow.path("classificazione").asText(null));
            row.put("percentualeDetraibilitaConfermata", dec(confirmedRow.path("percentualeDetraibilita")));
            row.put("imponibileConfermato", dec(confirmedRow.path("imponibileConfermato")));
            row.put("impostaConfermata", dec(confirmedRow.path("impostaConfermata")));
            if (apprendimentoSupervisionato != null && !snapshotAssente && n <= riepiloghi.size()) {
                row.put("apprendimento", apprendimentoSupervisionato.proposta(d, root, original, n - 1, regoleAttive, esempiApprendimento));
            } else {
                row.put("apprendimento", Map.of("stato", "NON_DISPONIBILE", "confidenza", "BASSA",
                    "spiegazione", "Motore supervisionato non disponibile o snapshot assente.", "applicato", false));
            }
            rows.add(row);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("documentoId", d.getId()); result.put("tipo", d.getTipo()); result.put("numeroDocumento", d.getNumeroDocumento());
        result.put("dataDocumento", d.getDataDocumento()); result.put("imponibileDocumento", d.getImponibile()); result.put("impostaDocumento", d.getImposta()); result.put("totaleDocumento", d.getTotale());
        result.put("direzioneSuggerita", direzioneDocumento(d, root));
        result.put("tipoDocumentoXml", root.path("campiDocumento").path("tipoDocumento").asText(
            root.path("tipoDocumentoXmlManuale").asText(root.path("tipoDocumentoXml").asText(""))));
        JsonNode fields = root.path("campiDocumento");
        boolean riepiloghiManuali = "INSERIMENTO_MANUALE".equals(root.path("origineRiepiloghiIva").asText(""));
        int parserVersion = fields.path("versioneParserIva").asInt(0);
        int snapshotVersion = root.path("rianalisiSnapshotVersione").asInt(0);
        boolean snapshotStale = !snapshotAssente && !riepiloghiManuali
            && (parserVersion < 4 || snapshotVersion < 4);
        result.put("statoRevisione", revision.path("stato").asText("DA_CONFERMARE"));
        result.put("versioneParserSnapshot", parserVersion);
        result.put("versioneParserCorrente", 4);
        result.put("versioneRianalisiSnapshot", snapshotVersion);
        result.put("snapshotStale", snapshotStale);
        result.put("rianalizzatoIl", root.path("rianalisiSnapshotIl").asText(null));
        int summaryCount = riepiloghi.isArray() ? riepiloghi.size() : 0;
        int detailCount = riepiloghiManuali ? summaryCount
            : fields.path("datiBeniServiziCompleti").path("DettaglioLinee").size();
        JsonNode q = fields.path("quadraturaIva");
        String statoRianalisi = q.path("statoRianalisi").asText("");
        String qState = snapshotAssente || summaryCount == 0 || !q.has("coerente")
            || "NON_RIANALIZZABILE".equals(statoRianalisi) ? "NON_RIANALIZZABILE"
            : riepiloghiManuali
                ? (q.path("coerente").asBoolean(false) ? "COERENTE" : "NON_COHERENTE")
                : (parserVersion < 4 || snapshotVersion < 4) ? "STALE"
                : q.path("coerente").asBoolean(false) ? "COERENTE" : "NON_COHERENTE";
        result.put("statoQuadratura", qState);
        result.put("conteggioRigheDettaglio", detailCount);
        result.put("differenzaConteggioDettaglioRiepilogo", detailCount - summaryCount);
        result.put("differenzeAnalitiche", q.path("gruppi"));
        result.put("differenzaTotale", q.path("differenzaTotale"));
        result.put("totaleCalcolato", q.path("totaleCalcolato"));
        result.put("totaleDichiarato", q.path("totaleDichiarato"));
        result.put("tolleranzaQuadratura", q.path("tolleranzaDocumentata"));
        result.put("anomalieQuadratura", q.path("anomalie"));
        result.put("differenzeAnalitichePresenti", !q.path("coerente").asBoolean(false));
        result.put("avvisiAnaliticiPresenti", q.path("anomalie").isArray() && !q.path("anomalie").isEmpty());
        result.put("conteggioRiepiloghiIva", summaryCount);
        result.put("ammessaAlMargineDocumentata", root.path("prevalidazioneMargineN5").path("ammessaAlMargine").asBoolean(
            root.path("campiDocumento").path("ammessaAlMargine").asBoolean(false)));
        result.put("veicoloMarginePrevalidatoId", root.path("prevalidazioneMargineN5").path("veicoloId").asText(null));
        result.put("propostaVeicoloN5", propostaVeicoloUnivoca(root, autos));
        result.put("aliquotaMarginePrevalidata", dec(root.path("prevalidazioneMargineN5").path("aliquotaMargine")));
        result.put("motivoPrevalidazioneMargine", root.path("prevalidazioneMargineN5").path("motivo").asText(null));
        result.put("righe", rows); result.put("totaleImpostaXml", money(xmlTax)); result.put("totaleImpostaAttesa", money(expectedTax));
        result.put("speseAccessorieDocumento", root.path("campiDocumento").path("datiGeneraliCompleti").path("DatiGeneraliDocumento").path("SpeseAccessorie").asText(null));
        result.put("arrotondamentoDocumento", root.path("campiDocumento").path("datiGeneraliCompleti").path("DatiGeneraliDocumento").path("Arrotondamento").asText(null));
        result.put("audit", root.path("auditRevisioneIva"));
        result.putAll(valutazioneEleggibilita(d, root, riepiloghi, revision, autoIds, regoleAttive, configurazione));
        return result;
    }

    private String descrizioniDettaglioPerRiepilogo(ObjectNode root, JsonNode riepilogo) {
        JsonNode fields = root.path("campiDocumento");
        JsonNode lines = fields.path("datiBeniServiziCompleti").path("DettaglioLinee");
        if (lines.isMissingNode() || lines.isNull()) {
            JsonNode body = fields.path("xmlCompleto").path("FatturaElettronicaBody");
            if (body.isArray() && body.size() == 1) body = body.get(0);
            lines = body.path("DatiBeniServizi").path("DettaglioLinee");
        }
        List<String> descriptions = new ArrayList<>();
        if (lines.isArray()) {
            for (JsonNode line : lines) {
                if (stessaChiaveIva(riepilogo.path("aliquotaIva"), riepilogo.path("natura"),
                        line.path("AliquotaIVA"), line.path("Natura"))) {
                    String description = line.path("Descrizione").asText("").trim();
                    if (!description.isBlank()) descriptions.add(description);
                }
            }
        } else if (lines.isObject()
                && stessaChiaveIva(riepilogo.path("aliquotaIva"), riepilogo.path("natura"),
                    lines.path("AliquotaIVA"), lines.path("Natura"))) {
            String description = lines.path("Descrizione").asText("").trim();
            if (!description.isBlank()) descriptions.add(description);
        }
        return String.join(" | ", descriptions);
    }

    private Map<String, Object> propostaVeicoloUnivoca(ObjectNode root, List<com.example.gestionale_auto.model.Auto> autos) {
        String evidence = root.path("campiDocumento").path("datiBeniServiziCompleti").toString().toUpperCase(Locale.ROOT);
        if (evidence.isBlank()) return Map.of("stato", "NESSUNA_PROPOSTA", "motivo", "Nessun dato identificativo veicolo rilevato nelle righe XML.");
        List<com.example.gestionale_auto.model.Auto> matches = autos.stream().filter(auto -> {
            String vin = Objects.toString(auto.getNumeroTelaio(), "").trim().toUpperCase(Locale.ROOT);
            String plate = Objects.toString(auto.getTarga(), "").trim().toUpperCase(Locale.ROOT);
            String brand = Objects.toString(auto.getMarca(), "").trim().toUpperCase(Locale.ROOT);
            String model = Objects.toString(auto.getModello(), "").trim().toUpperCase(Locale.ROOT);
            boolean exactVinOrPlate = (!vin.isBlank() && evidence.contains(vin)) || (!plate.isBlank() && evidence.contains(plate));
            boolean exactBrandModelPhrase = !brand.isBlank() && !model.isBlank() && evidence.contains(brand + " " + model);
            return exactVinOrPlate || exactBrandModelPhrase;
        }).toList();
        if (matches.size() != 1) return Map.of("stato", matches.isEmpty() ? "NESSUNA_PROPOSTA" : "AMBIGUO",
            "candidati", matches.size(), "motivo", matches.isEmpty()
                ? "Nessuna corrispondenza esatta VIN/targa: selezione manuale obbligatoria."
                : "Più veicoli corrispondono: collegamento bloccato.");
        var auto = matches.get(0);
        Map<String,Object> candidate = new LinkedHashMap<>();
        candidate.put("stato","PROPOSTA_UNIVOCA"); candidate.put("veicoloId",auto.getId());
        candidate.put("targa",auto.getTarga()); candidate.put("numeroTelaio",auto.getNumeroTelaio());
        candidate.put("marca",auto.getMarca()); candidate.put("modello",auto.getModello());
        candidate.put("motivo","Corrispondenza esatta identificativo; richiede selezione e attestazioni umane.");
        return candidate;
    }

    private Map<String, Object> valutazioneEleggibilita(DocumentoAmministrativo documento,
            ObjectNode root, JsonNode riepiloghi, JsonNode revisione) {
        List<com.example.gestionale_auto.model.Auto> autos = autoRepository.findAll();
        Set<Long> autoIds = autos.stream().map(com.example.gestionale_auto.model.Auto::getId)
            .filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        ConfigurazioneIva configurazione = configurazioniIva.findById(1L).orElse(null);
        return valutazioneEleggibilita(documento, root, riepiloghi, revisione, autoIds,
            caricaRegoleAttive(), configurazione);
    }

    private Map<String, Object> valutazioneEleggibilita(DocumentoAmministrativo documento,
            ObjectNode root, JsonNode riepiloghi, JsonNode revisione, Set<Long> autoIds,
            List<RegolaClassificazioneIva> regoleAttive, ConfigurazioneIva configurazione) {
        JsonNode prevalidation = root.path("prevalidazioneMargineN5");
        String vehicleId = prevalidation.path("veicoloId").asText("");
        Long vehicle = null;
        try { if (!vehicleId.isBlank()) vehicle = Long.valueOf(vehicleId); } catch (NumberFormatException ignored) { }
        boolean vehicleExists = vehicle != null && autoIds.contains(vehicle);
        String tipoXml = root.path("campiDocumento").path("tipoDocumento").asText(
            root.path("tipoDocumentoXmlManuale").asText(root.path("tipoDocumentoXml").asText("")));
        boolean periodClosed = documento.getDataDocumento() != null
            && (liquidazioni.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
                    StatoLiquidazionePeriodicaIva.CONFERMATA, documento.getDataDocumento(), documento.getDataDocumento())
                || liquidazioniMargine.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
                    StatoLiquidazioneMargineGlobale.CONFERMATA, documento.getDataDocumento(), documento.getDataDocumento()));
        List<ValutazioneEleggibilitaIva.Riga> rows = new ArrayList<>();
        if (riepiloghi != null && riepiloghi.isArray()) {
            int index = 0;
            for (JsonNode original : riepiloghi) {
                JsonNode confirmed = revisione.path("righe").path(index++);
                String nature = original.path("natura").asText("");
                boolean reverse = nature.toUpperCase(Locale.ROOT).startsWith("N6")
                    || Set.of("TD16", "TD17", "TD18", "TD19").contains(tipoXml.toUpperCase(Locale.ROOT));
                boolean note = Set.of("TD04", "TD05").contains(tipoXml.toUpperCase(Locale.ROOT))
                    && confirmed.path("documentoOrigineId").asText("").isBlank();
                List<RegolaClassificazioneIva> matchedRules = regoleAttiveCorrispondenti(documento, root, original, index - 1, regoleAttive);
                if (!matchedRules.isEmpty()) {
                    int highestPriority = matchedRules.stream().mapToInt(RegolaClassificazioneIva::getPriorita).min().orElse(Integer.MAX_VALUE);
                    matchedRules = matchedRules.stream().filter(rule -> rule.getPriorita() == highestPriority).toList();
                }
                int approvedRules = matchedRules.size();
                RegolaClassificazioneIva uniqueRule = approvedRules == 1 ? matchedRules.get(0) : null;
                boolean classified = uniqueRule != null || ("CONFERMATA_STAGING".equals(revisione.path("stato").asText())
                    && !confirmed.path("trattamento").asText("DA_VERIFICARE").equals("DA_VERIFICARE"));
                boolean deductionExplicit = uniqueRule != null ? uniqueRule.getPercentualeDetraibilita() != null
                    : !confirmed.path("percentualeDetraibilita").isMissingNode() && !confirmed.path("percentualeDetraibilita").isNull();
                String approvedTreatment = uniqueRule != null ? uniqueRule.getTrattamento()
                    : confirmed.path("versioneRegolaApprovata").asInt(0) > 0 ? confirmed.path("trattamento").asText("") : null;
                rows.add(new ValutazioneEleggibilitaIva.Riga(
                    nature, dec(original.path("aliquotaIva")), dec(original.path("imponibile")),
                    dec(original.path("imposta")), original.path("esigibilitaIva").asText(""),
                    reverse, note, approvedRules, classified, deductionExplicit, approvedTreatment));
            }
        }
        boolean permuta = "PERMUTA".equalsIgnoreCase(tipoXml)
            || root.path("campiDocumento").path("permuta").asBoolean(false);
        boolean acconto = Set.of("TD02", "TD03").contains(tipoXml.toUpperCase(Locale.ROOT));
        boolean estero = Set.of("TD17", "TD18", "TD19").contains(tipoXml.toUpperCase(Locale.ROOT))
            || root.path("campiDocumento").path("operazioneEstera").asBoolean(false);
        ValutazioneEleggibilitaIva.Esito outcome = ValutazioneEleggibilitaIva.valuta(
            new ValutazioneEleggibilitaIva.Documento(
                root.path("campiDocumento").path("versioneParserIva").asInt(0), 4,
                quadraturaSnapshotOk(root), direzioneDocumento(documento, root), tipoXml,
                periodClosed, root.path("duplicato").asBoolean(false),
                vehicle != null, vehicleExists,
                prevalidation.path("provenienzaVerificata").asBoolean(false),
                prevalidation.path("mancataDetrazioneDocumentata").asBoolean(false),
                prevalidation.path("riferimentoProva").asText(""),
                permuta, acconto, estero, metodoMargineGlobaleConfermato(documento.getDataDocumento(), configurazione), rows));
        List<Map<String, Object>> proposals = outcome.righe().stream().map(row -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("numeroRiga", row.numeroRiga());
            item.put("trattamentoProposto", row.trattamentoProposto());
            item.put("certezza", row.certezza());
            item.put("motivazione", row.motivazione());
            item.put("eccezioni", row.eccezioni().stream().map(Enum::name).toList());
            return item;
        }).toList();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("eleggibileMassiva", outcome.eleggibileMassiva());
        result.put("statoEleggibilita", outcome.stato());
        result.put("eccezioniEleggibilita", outcome.eccezioni().stream().map(Enum::name).toList());
        result.put("proposteClassificazione", proposals);
        result.put("notaEleggibilita", "Valutazione preliminare deterministica: non valida la registrazione IVA e non sostituisce la decisione fiscale.");
        return result;
    }

    private List<RegolaClassificazioneIva> caricaRegoleAttive() {
        return regoleIva == null ? List.of()
            : regoleIva.findAllByStatoOrderByPrioritaAsc(RegolaClassificazioneIva.Stato.ATTIVA);
    }

    private List<RegolaClassificazioneIva> regoleAttiveCorrispondenti(DocumentoAmministrativo documento, ObjectNode root, JsonNode row, int rowIndex, List<RegolaClassificazioneIva> regoleDisponibili) {
        if (regoleDisponibili == null || regoleDisponibili.isEmpty()) return List.of();
        String direction = direzioneDocumento(documento, root);
        String tipo = root.path("campiDocumento").path("tipoDocumento").asText("");
        String nature = row.path("natura").asText("");
        BigDecimal rate = dec(row.path("aliquotaIva"));
        JsonNode detailLines = root.path("campiDocumento").path("datiBeniServiziCompleti").path("DettaglioLinee");
        String description = detailLines.isArray() && rowIndex >= 0 && rowIndex < detailLines.size()
            ? detailLines.get(rowIndex).path("Descrizione").asText("").toLowerCase(Locale.ROOT) : "";
        String supplier = root.path("campiDocumento").path("datiGeneraliCompleti").toString();
        return regoleDisponibili.stream()
            .filter(rule -> rule.getValidaDal() == null || (documento.getDataDocumento() != null && !documento.getDataDocumento().isBefore(rule.getValidaDal())))
            .filter(rule -> rule.getValidaAl() == null || (documento.getDataDocumento() != null && !documento.getDataDocumento().isAfter(rule.getValidaAl())))
            .filter(rule -> blankOrEquals(rule.getDirezione(), direction))
            .filter(rule -> blankOrEquals(rule.getTipoDocumento(), tipo))
            .filter(rule -> blankOrEquals(rule.getNatura(), nature))
            .filter(rule -> rule.getAliquota() == null || (rate != null && rate.compareTo(rule.getAliquota()) == 0))
            .filter(rule -> rule.getPivaFornitore() == null || rule.getPivaFornitore().isBlank()
                || rule.getPivaFornitore().replaceAll("\\s","").equals(partitaIvaControparte(root, direction)))
            .filter(rule -> rule.getDescrizioneContiene() == null || rule.getDescrizioneContiene().isBlank()
                || (!description.isBlank() && description.contains(rule.getDescrizioneContiene().toLowerCase(Locale.ROOT))))
            .filter(rule -> rule.getVeicoloId() == null || root.path("prevalidazioneMargineN5").path("veicoloId").asText("").equals(rule.getVeicoloId().toString()))
            .toList();
    }

    private String partitaIvaControparte(ObjectNode root, String direction) {
        String key = "ACQUISTO".equalsIgnoreCase(direction) ? "cedentePrestatore"
            : "VENDITA".equalsIgnoreCase(direction) ? "cessionarioCommittente" : "";
        if (key.isBlank()) return "";
        JsonNode party = root.path(key);
        if (party.isMissingNode()) party = root.path("campiDocumento").path(key);
        String vat = party.path("partitaIva").asText("");
        if (vat.isBlank()) vat = party.path("DatiAnagrafici").path("IdFiscaleIVA").path("IdCodice").asText("");
        return vat.replaceAll("\\s","").trim();
    }

    private boolean blankOrEquals(String criterion, String actual) {
        return criterion == null || criterion.isBlank() || criterion.equalsIgnoreCase(Objects.toString(actual, ""));
    }

    private boolean coerenteClassificazione(String classification, String treatment, String direction) {
        if ("SPESA_RIPARAZIONE_MARGINE".equals(classification) || "SPESA_ACCESSORIA_MARGINE".equals(classification)) {
            return "ACQUISTO".equals(direction) && TRATTAMENTI.contains(treatment) && !"DA_VERIFICARE".equals(treatment);
        }
        if (classification.contains("MARGINE")) {
            // La scelta del registro (margine/ordinario) è distinta dal codice Natura IVA XML.
            // La coerenza del trattamento effettivo rispetto alla Natura è verificata separatamente.
            if (classification.startsWith("ACQUISTO_VEICOLO") || classification.startsWith("NOTA_CREDITO_ACQUISTO")
                    || classification.startsWith("NOTA_DEBITO_ACQUISTO")) return "ACQUISTO".equals(direction);
            if (classification.startsWith("VENDITA_VEICOLO") || classification.startsWith("NOTA_CREDITO_VENDITA")
                    || classification.startsWith("NOTA_DEBITO_VENDITA")) return "VENDITA".equals(direction);
        }
        if ("REVERSE_CHARGE".equals(classification)) return "REVERSE_CHARGE".equals(treatment);
        if ("ESENTE".equals(classification)) return "ESENTE".equals(treatment);
        if ("NON_IMPONIBILE".equals(classification)) return "NON_IMPONIBILE".equals(treatment);
        if ("FUORI_CAMPO".equals(classification)) return "FUORI_CAMPO".equals(treatment);
        if ("ALTRO".equals(classification)) return "ALTRO".equals(treatment);
        return "ORDINARIO".equals(treatment) && Set.of("VENDITA_ORDINARIA", "SPESA_DETRAIBILE",
            "SPESA_INDETRAIBILE", "SPESA_PARZIALE").contains(classification);
    }

    private boolean coerenteTipoDocumento(DocumentoAmministrativo.Tipo tipo, String classification) {
        if (classification.startsWith("NOTA_CREDITO_")) return tipo == DocumentoAmministrativo.Tipo.NOTA_CREDITO;
        if (classification.startsWith("NOTA_DEBITO_")) return tipo == DocumentoAmministrativo.Tipo.NOTA_DEBITO;
        return true;
    }

    private boolean coerenteNatura(String natura, String trattamento, String riferimentoNormativo, String classificazione) {
        if (natura == null || natura.isBlank()) return true;
        if (natura.startsWith("N1") || natura.startsWith("N2")) return "FUORI_CAMPO".equals(trattamento);
        if (natura.startsWith("N3")) return "NON_IMPONIBILE".equals(trattamento);
        if (natura.startsWith("N4")) {
            if ("ESENTE".equals(trattamento)) return true;
            // Eccezione stretta: un acquisto esente ex art. 10, n. 27-quinquies
            // può rientrare nel margine solo con scelta esplicita, veicolo e prova.
            if ("REGIME_MARGINE".equals(trattamento) && classificazione != null && classificazione.contains("MARGINE")) {
                String reference = Objects.toString(riferimentoNormativo, "").toLowerCase(Locale.ROOT)
                    .replaceAll("\\s+", " ");
                boolean legacy2026 = reference.contains("art. 10") && reference.contains("27") && reference.contains("quinquies");
                boolean testoUnico2027 = reference.contains("art. 37")
                    && (reference.contains("lettera gg") || reference.contains("lett. gg") || reference.contains("gg)"));
                return legacy2026 || testoUnico2027;
            }
            return false;
        }
        if (natura.startsWith("N5")) return "REGIME_MARGINE".equals(trattamento);
        if (natura.startsWith("N6")) return "REVERSE_CHARGE".equals(trattamento);
        return "ALTRO".equals(trattamento);
    }

    private String classificaNatura(String natura, BigDecimal rate) {
        // Unico suggerimento automatico ammesso dal processo: N5 -> registro margine,
        // comunque subordinato ai controlli documentali e al collegamento del veicolo.
        if ("N5".equalsIgnoreCase(Objects.toString(natura, "").trim())) return "N5_MARGINE_DA_VERIFICARE";
        // Aliquote 22/10/4 e tutte le altre Nature richiedono una scelta esplicita di Simone.
        return "SCELTA_SIMONE_OBBLIGATORIA";
    }

    private BigDecimal calcolaImposta(BigDecimal imponibile, BigDecimal aliquota, String natura) {
        if (imponibile == null || aliquota == null || aliquota.signum() <= 0 || (natura != null && !natura.isBlank())) return null;
        return money(imponibile.multiply(aliquota).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP));
    }

    private void verificaPeriodoAperto(LocalDate data) {
        if (data != null && (liquidazioni.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
                StatoLiquidazionePeriodicaIva.CONFERMATA, data, data)
            || liquidazioniMargine.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
                StatoLiquidazioneMargineGlobale.CONFERMATA, data, data))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Il periodo IVA è chiuso: la revisione è bloccata.");
        }
    }

    private void validaPeriodo(LocalDate dal, LocalDate al) {
        if (dal == null || al == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
            "Periodo incompleto: indicare entrambe le date di inizio (dal) e fine (al).");
        if (dal.isAfter(al)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
            "Intervallo non valido: la data iniziale è successiva alla data finale.");
    }

    private boolean trimestreValido(LocalDate dal, LocalDate al) {
        int q = (dal.getMonthValue() - 1) / 3;
        LocalDate start = LocalDate.of(dal.getYear(), q * 3 + 1, 1);
        return dal.equals(start) && al.equals(start.plusMonths(3).minusDays(1));
    }

    private DocumentoAmministrativo carica(Long id) {
        return documenti.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento non trovato."));
    }

    private ObjectNode snapshot(String json) {
        if (json == null || json.isBlank()) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Snapshot XML assente.");
        try { JsonNode node = mapper.readTree(json); return node instanceof ObjectNode o ? o : mapper.createObjectNode(); }
        catch (Exception e) { throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Snapshot documentale non leggibile."); }
    }

    private String serializza(ObjectNode node) {
        try { return mapper.writeValueAsString(node); }
        catch (Exception e) { throw new IllegalStateException("Impossibile salvare la revisione IVA.", e); }
    }

    private BigDecimal dec(JsonNode n) {
        if (n == null || n.isMissingNode() || n.isNull() || n.asText().isBlank()) return null;
        try { return new BigDecimal(n.asText().replace(',', '.')); } catch (Exception e) { return null; }
    }

    private BigDecimal nvl(BigDecimal n) { return n == null ? ZERO : n; }
    private BigDecimal money(BigDecimal n) { return n == null ? ZERO : n.setScale(2, RoundingMode.HALF_UP); }
    private String utenteCorrente() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a == null || a.getName() == null ? "utente-non-identificato" : a.getName();
    }
}
