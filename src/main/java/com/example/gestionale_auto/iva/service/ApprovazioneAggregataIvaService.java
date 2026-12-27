package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.VectoBuildInfo;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Approvazione circoscritta dell'anteprima aggregata IVA.
 * Non introduce tabelle: il verbale append-only è conservato nei metadati audit
 * dello snapshot di ogni documento incluso. Il contenuto fiscale originale viene
 * escluso dal calcolo dei metadati di approvazione e non viene riscritto semanticamente.
 */
@Service
@RequiredArgsConstructor
public class ApprovazioneAggregataIvaService {
    private static final String APPROVAL = "approvazioneAggregataIva";
    private static final String AUDIT = "auditApprovazioneAggregataIva";
    private static final int TTL_MIN = 5;
    private static final int TTL_MAX = 1440;

    private final DocumentoAmministrativoRepository documenti;
    private final ObjectMapper mapper;

    @Value("${vecto.iva.aggregate-approval.enabled:false}")
    private boolean enabled;

    @Value("${vecto.environment.isolated:false}")
    private boolean isolated;

    private boolean abilitata() { return enabled && isolated; }

    @Transactional(readOnly = true)
    public Map<String, Object> anteprima(LocalDate dal, LocalDate al) {
        validaPeriodo(dal, al);
        List<DocumentoAmministrativo> inclusi = documentiInclusi(dal, al);
        if (inclusi.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Nessun documento con righe IVA estratte nel periodo: non è possibile approvare un perimetro vuoto.");
        }
        String hash = hashPerimetro(dal, al, inclusi);
        List<Long> ids = inclusi.stream().map(DocumentoAmministrativo::getId).toList();
        List<Map<String, Object>> stati = inclusi.stream().map(d -> statoDocumento(d, hash, dal, al, ids)).toList();
        boolean stessaApprovazione = stati.stream().map(s -> Objects.toString(s.get("approvalId"), ""))
            .filter(id -> !id.isBlank()).distinct().count() == 1;
        return Map.ofEntries(
            Map.entry("versioneEndpoint", VectoBuildInfo.VERSION), Map.entry("versioneContratto", VectoBuildInfo.VERSION),
            Map.entry("dal", dal), Map.entry("al", al), Map.entry("documentoIds", ids),
            Map.entry("documenti", ids.size()), Map.entry("snapshotHash", hash),
            Map.entry("stato", stessaApprovazione && stati.stream().allMatch(s -> Boolean.TRUE.equals(s.get("approvato")))
                ? "APPROVATA" : "DA_APPROVARE"),
            Map.entry("dettaglio", stati), Map.entry("nessunaScritturaFiscale", true),
            Map.entry("schemaModificato", false), Map.entry("abilitata", abilitata()),
            Map.entry("bloccoAmbiente", abilitata() ? "" :
                "Approvazione disabilitata: richiede sia vecto.iva.aggregate-approval.enabled=true sia vecto.environment.isolated=true su un backend/database isolato."));
    }

    @Transactional
    public Map<String, Object> approva(Map<String, Object> request) {
        if (!VectoBuildInfo.VERSION.equals(Objects.toString(request.get("versioneContratto"), ""))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Contratto approvazione aggregata non compatibile: richiesta versione " + VectoBuildInfo.VERSION + ".");
        }
        if (!abilitata()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Approvazione aggregata disabilitata su questo backend: configurare prima un ambiente/database di staging isolato.");
        }
        LocalDate dal = data(request.get("dal"), "dal");
        LocalDate al = data(request.get("al"), "al");
        validaPeriodo(dal, al);
        String reviewer = utenteCorrente();
        if (!"admin".equalsIgnoreCase(reviewer)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "L'approvazione dell'anteprima aggregata è riservata all'utente admin.");
        }
        List<Long> richiesti = ids(request.get("documentoIds"));
        String hashAtteso = testo(request.get("snapshotHash"), "snapshotHash");
        String motivo = testo(request.get("motivo"), "motivo");
        int ttl = numero(request.get("ttlMinuti"), 60);
        if (ttl < TTL_MIN || ttl > TTL_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La scadenza deve essere compresa tra 5 e 1440 minuti.");
        }
        List<DocumentoAmministrativo> inclusi = documentiInclusi(dal, al);
        List<Long> correnti = inclusi.stream().map(DocumentoAmministrativo::getId).toList();
        String hashCorrente = hashPerimetro(dal, al, inclusi);
        if (!correnti.equals(richiesti) || !hashCorrente.equals(hashAtteso)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Anteprima non più valida: periodo, insieme documenti o contenuto sono cambiati. Ricalcolare l'anteprima.");
        }
        String approvalId = UUID.randomUUID().toString();
        Instant approvedAt = Instant.now();
        Instant expiresAt = approvedAt.plusSeconds(ttl * 60L);
        List<DocumentoAmministrativo> locked = new ArrayList<>();
        for (Long id : richiesti) {
            locked.add(documenti.findByIdForUpdate(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "Documento rimosso durante l'approvazione.")));
        }
        // Ricalcolo dopo i lock: nessuna approvazione su dati modificati tra preflight e scrittura.
        List<DocumentoAmministrativo> dopoLock = documentiInclusi(dal, al);
        List<Long> idsDopoLock = dopoLock.stream().map(DocumentoAmministrativo::getId).toList();
        if (!idsDopoLock.equals(richiesti) || !hashCorrente.equals(hashPerimetro(dal, al, dopoLock))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Snapshot o insieme documenti modificato durante l'approvazione.");
        }
        for (DocumentoAmministrativo d : locked) {
            ObjectNode root = snapshot(d);
            ObjectNode record = mapper.createObjectNode();
            record.put("id", approvalId);
            record.put("dal", dal.toString());
            record.put("al", al.toString());
            record.put("snapshotHash", hashCorrente);
            record.put("approvedBy", reviewer);
            record.put("approvedAt", approvedAt.toString());
            record.put("expiresAt", expiresAt.toString());
            record.put("revoked", false);
            record.put("motivo", motivo);
            record.set("documentoIds", mapper.valueToTree(richiesti));
            root.set(APPROVAL, record);
            root.put("liquidazioneAggregataApprovata", true);
            evento(root, "APPROVAZIONE", reviewer, motivo, approvalId, hashCorrente, approvedAt);
            d.setDatiEstratti(serializza(root));
        }
        documenti.saveAll(locked);
        return Map.ofEntries(
            Map.entry("versioneEndpoint", VectoBuildInfo.VERSION), Map.entry("versioneContratto", VectoBuildInfo.VERSION),
            Map.entry("id", approvalId), Map.entry("dal", dal), Map.entry("al", al),
            Map.entry("documentoIds", richiesti), Map.entry("documenti", richiesti.size()),
            Map.entry("snapshotHash", hashCorrente), Map.entry("approvedBy", reviewer),
            Map.entry("approvedAt", approvedAt), Map.entry("expiresAt", expiresAt),
            Map.entry("stato", "APPROVATA"), Map.entry("nessunaValidazioneFiscale", true),
            Map.entry("nessunaLiquidazione", true));
    }

    @Transactional
    public Map<String, Object> revoca(String approvalId, String motivo) {
        if (motivo == null || motivo.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "La motivazione della revoca è obbligatoria.");
        }
        String reviewer = utenteCorrente();
        if (!"admin".equalsIgnoreCase(reviewer)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Revoca riservata all'utente admin.");
        }
        List<DocumentoAmministrativo> candidati = documenti.findAll();
        List<DocumentoAmministrativo> matched = candidati.stream()
            .filter(d -> contieneApproval(d, approvalId)).toList();
        if (matched.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Approvazione non trovata.");
        Instant now = Instant.now();
        for (DocumentoAmministrativo candidate : matched) {
            DocumentoAmministrativo d = documenti.findByIdForUpdate(candidate.getId()).orElseThrow();
            ObjectNode root = snapshot(d);
            JsonNode current = root.path(APPROVAL);
            if (!approvalId.equals(current.path("id").asText())) continue;
            ((ObjectNode) current).put("revoked", true);
            ((ObjectNode) current).put("revokedBy", reviewer);
            ((ObjectNode) current).put("revokedAt", now.toString());
            ((ObjectNode) current).put("revocationReason", motivo);
            root.put("liquidazioneAggregataApprovata", false);
            evento(root, "REVOCA", reviewer, motivo, approvalId,
                current.path("snapshotHash").asText(""), now);
            d.setDatiEstratti(serializza(root));
            documenti.save(d);
        }
        return Map.of("id", approvalId, "stato", "REVOCATA", "documenti", matched.size(),
            "revokedBy", reviewer, "revokedAt", now, "motivo", motivo);
    }

    @Transactional(readOnly = true)
    public boolean documentoApprovato(DocumentoAmministrativo documento) {
        if (documento == null || documento.getDatiEstratti() == null) return false;
        try {
            JsonNode root = mapper.readTree(documento.getDatiEstratti());
            JsonNode approval = root.path(APPROVAL);
            if (!root.path("liquidazioneAggregataApprovata").asBoolean(false)
                    || approval.isMissingNode() || approval.path("revoked").asBoolean(true)) return false;
            Instant expires = Instant.parse(approval.path("expiresAt").asText());
            if (!expires.isAfter(Instant.now())) return false;
            LocalDate dal = LocalDate.parse(approval.path("dal").asText());
            LocalDate al = LocalDate.parse(approval.path("al").asText());
            if (documento.getDataDocumento().isBefore(dal) || documento.getDataDocumento().isAfter(al)) return false;
            List<Long> ids = ids(approval.path("documentoIds"));
            if (!ids.contains(documento.getId())) return false;
            List<DocumentoAmministrativo> current = documentiInclusi(dal, al);
            List<Long> currentIds = current.stream().map(DocumentoAmministrativo::getId).toList();
            if (!currentIds.equals(ids)) return false;
            String currentHash = hashPerimetro(dal, al, current);
            if (!currentHash.equals(approval.path("snapshotHash").asText())) return false;
            return current.stream().allMatch(d -> {
                try {
                    JsonNode a = mapper.readTree(d.getDatiEstratti()).path(APPROVAL);
                    return approval.path("id").asText().equals(a.path("id").asText())
                        && !a.path("revoked").asBoolean(true)
                        && Instant.parse(a.path("expiresAt").asText()).isAfter(Instant.now())
                        && currentHash.equals(a.path("snapshotHash").asText());
                } catch (Exception e) { return false; }
            });
        } catch (Exception e) {
            return false;
        }
    }

    public boolean richiedeApprovazione(DocumentoAmministrativo documento) {
        if (documento == null || documento.getDatiEstratti() == null) return false;
        try {
            JsonNode root = mapper.readTree(documento.getDatiEstratti());
            return root.path("riepiloghiIva").isArray() || root.path("riepiloghiIvaManuali").isArray();
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Snapshot IVA non leggibile.", e);
        }
    }

    private List<DocumentoAmministrativo> documentiInclusi(LocalDate dal, LocalDate al) {
        return documenti.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(dal, al)
            .stream().filter(this::haRigheIva).toList();
    }

    private boolean haRigheIva(DocumentoAmministrativo d) {
        try {
            JsonNode root = mapper.readTree(d.getDatiEstratti());
            return root.path("riepiloghiIva").isArray() || root.path("riepiloghiIvaManuali").isArray();
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Snapshot IVA non leggibile per documento " + d.getId() + ".", e);
        }
    }

    private String hashPerimetro(LocalDate dal, LocalDate al, List<DocumentoAmministrativo> docs) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update((dal + "|" + al + "|").getBytes(StandardCharsets.UTF_8));
            for (DocumentoAmministrativo d : docs) {
                ObjectNode root = snapshot(d);
                root.remove(Set.of(APPROVAL, AUDIT, "liquidazioneAggregataApprovata"));
                String base = d.getId() + "|" + d.getTipo() + "|" + d.getStato() + "|"
                    + d.getDataDocumento() + "|" + Objects.toString(d.getNumeroDocumento(), "") + "|"
                    + Objects.toString(d.getImponibile(), "") + "|" + Objects.toString(d.getImposta(), "") + "|"
                    + Objects.toString(d.getTotale(), "") + "|" + root.toString() + "\n";
                digest.update(base.getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            throw new IllegalStateException("Impossibile calcolare hash dello snapshot aggregato.", e);
        }
    }

    private Map<String, Object> statoDocumento(DocumentoAmministrativo d, String hash,
            LocalDate dal, LocalDate al, List<Long> scopeIds) {
        try {
            JsonNode root = mapper.readTree(d.getDatiEstratti());
            JsonNode a = root.path(APPROVAL);
            boolean ok = hash.equals(a.path("snapshotHash").asText())
                && !a.path("revoked").asBoolean(true)
                && a.path("expiresAt").isTextual()
                && Instant.parse(a.path("expiresAt").asText()).isAfter(Instant.now())
                && dal.toString().equals(a.path("dal").asText())
                && al.toString().equals(a.path("al").asText())
                && scopeIds.equals(ids(a.path("documentoIds")))
                && !a.path("id").asText().isBlank();
            List<Map<String, Object>> audit = new ArrayList<>();
            JsonNode events = root.path(AUDIT);
            if (events.isArray()) {
                events.forEach(event -> audit.add(Map.of(
                    "azione", event.path("azione").asText(""),
                    "utente", event.path("utente").asText(""),
                    "motivo", event.path("motivo").asText(""),
                    "approvalId", event.path("approvalId").asText(""),
                    "snapshotHash", event.path("snapshotHash").asText(""),
                    "data", event.path("data").asText(""))));
            }
            return Map.of("documentoId", d.getId(), "approvato", ok,
                "expiresAt", a.path("expiresAt").asText(""), "approvalId", a.path("id").asText(""),
                "approvedBy", a.path("approvedBy").asText(""), "approvedAt", a.path("approvedAt").asText(""),
                "revoked", a.path("revoked").asBoolean(false), "audit", audit);
        } catch (Exception e) {
            return Map.of("documentoId", d.getId(), "approvato", false, "expiresAt", "", "approvalId", "");
        }
    }

    private ObjectNode snapshot(DocumentoAmministrativo d) {
        try {
            JsonNode node = d.getDatiEstratti() == null || d.getDatiEstratti().isBlank()
                ? mapper.createObjectNode() : mapper.readTree(d.getDatiEstratti());
            return node instanceof ObjectNode object ? object.deepCopy() : mapper.createObjectNode();
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Snapshot IVA non leggibile.", e);
        }
    }

    private void evento(ObjectNode root, String azione, String utente, String motivo,
                        String approvalId, String hash, Instant at) {
        var events = root.withArray(AUDIT);
        ObjectNode event = mapper.createObjectNode();
        event.put("azione", azione); event.put("utente", utente); event.put("motivo", motivo);
        event.put("approvalId", approvalId); event.put("snapshotHash", hash); event.put("data", at.toString());
        events.add(event);
    }

    private boolean contieneApproval(DocumentoAmministrativo d, String id) {
        try { return id.equals(mapper.readTree(d.getDatiEstratti()).path(APPROVAL).path("id").asText()); }
        catch (Exception e) { return false; }
    }

    private List<Long> ids(Object value) {
        if (value instanceof List<?> list) return list.stream().map(v -> Long.valueOf(v.toString())).toList();
        if (value instanceof JsonNode node && node.isArray()) {
            List<Long> out = new ArrayList<>(); node.forEach(v -> out.add(v.longValue())); return out;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "documentoIds non validi.");
    }

    private LocalDate data(Object value, String campo) {
        try { return LocalDate.parse(Objects.toString(value, "")); }
        catch (Exception e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Campo " + campo + " non valido."); }
    }
    private String testo(Object value, String campo) {
        String result = Objects.toString(value, "").trim();
        if (result.isBlank() || result.length() > 1000)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Campo " + campo + " obbligatorio (max 1000 caratteri).");
        return result;
    }
    private int numero(Object value, int fallback) {
        try { return value == null ? fallback : Integer.parseInt(value.toString()); }
        catch (Exception e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ttlMinuti non valido."); }
    }
    private void validaPeriodo(LocalDate dal, LocalDate al) {
        if (dal == null || al == null || dal.isAfter(al) || dal.plusYears(1).isBefore(al))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Periodo non valido (massimo 12 mesi).");
    }
    private String serializza(ObjectNode root) {
        try { return mapper.writeValueAsString(root); }
        catch (Exception e) { throw new IllegalStateException("Impossibile salvare audit approvazione.", e); }
    }
    private String utenteCorrente() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null || auth.getName() == null || auth.getName().isBlank()
            ? "utente-non-identificato" : auth.getName();
    }
}
