package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.dto.AnteprimaConfigurazioneCausaleRequest;
import com.example.gestionale_auto.contabilita.dto.AnteprimaConfigurazioneCausaleResponse;
import com.example.gestionale_auto.contabilita.dto.GruppoCausaleDocumentoResponse;
import com.example.gestionale_auto.contabilita.model.*;
import com.example.gestionale_auto.contabilita.repository.CausaleContabileRepository;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ConfigurazioneCausaliGruppoService {
    private static final String NON_DEFINITO = "DA_VERIFICARE";

    private final DocumentoAmministrativoRepository documenti;
    private final CausaleContabileRepository causali;
    private final PrimaNotaRepository primaNota;
    private final RegistrazioneIvaRepository registrazioniIva;
    private final PropostaContabileService simulatore;
    private final ObjectMapper mapper;

    @Transactional(readOnly = true)
    public List<GruppoCausaleDocumentoResponse> gruppi() {
        Map<Long, RegistrazioneIva> ivaPerDocumento = registrazioniIva.findAllByOrderByDataRegistrazioneDescIdDesc()
            .stream().collect(Collectors.toMap(r -> r.getDocumento().getId(), r -> r, (a, b) -> a));
        Map<String, List<DocumentoAmministrativo>> raggruppati = documenti.findAllByOrderByDataDocumentoDescIdDesc()
            .stream()
            .filter(d -> d.getStato() != DocumentoAmministrativo.Stato.ARCHIVIATO)
            .collect(Collectors.groupingBy(d -> chiave(d, ivaPerDocumento), LinkedHashMap::new, Collectors.toList()));

        return raggruppati.entrySet().stream().map(entry -> {
            String[] parti = entry.getKey().split("\\|", -1);
            List<DocumentoAmministrativo> docs = entry.getValue();
            List<String> blocchi = new ArrayList<>();
            if (NON_DEFINITO.equals(parti[1])) blocchi.add("Direzione non confermata: verificare i documenti prima di configurare la causale.");
            if (NON_DEFINITO.equals(parti[2])) blocchi.add("Trattamento IVA non classificato o non univoco.");
            List<CausaleContabile> candidate = causali.findAllByTipoDocumentoAndAttivaTrueOrderByIdAsc(
                DocumentoAmministrativo.Tipo.valueOf(parti[0]));
            Set<Long> anagraficheGruppo = docs.stream().map(DocumentoAmministrativo::getAnagrafica)
                .filter(Objects::nonNull).map(a -> a.getId()).collect(Collectors.toSet());
            boolean controparteUnica = anagraficheGruppo.size() == 1
                && docs.stream().allMatch(d -> d.getAnagrafica() != null);
            List<CausaleContabile> specifiche = !controparteUnica ? List.of()
                : candidate.stream().filter(c -> c.getAnagrafica() != null
                    && c.getAnagrafica().getId().equals(anagraficheGruppo.iterator().next())).toList();
            List<CausaleContabile> generiche = candidate.stream().filter(c -> c.getAnagrafica() == null).toList();
            CausaleContabile suggerita = specifiche.size() == 1 ? specifiche.get(0)
                : specifiche.isEmpty() && generiche.size() == 1 ? generiche.get(0) : null;
            if (suggerita == null) blocchi.add("Causale non univoca: serve una scelta esplicita.");
            BigDecimal totale = docs.stream().map(DocumentoAmministrativo::getTotale)
                .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
            List<String> esempi = docs.stream().limit(3).map(d ->
                d.getDataDocumento() + " · " + (d.getTotale() == null ? "importo assente" : d.getTotale().toPlainString() + " " + d.getValuta()))
                .toList();
            long bloccati = docs.stream().filter(d -> d.getTotale() == null
                || NON_DEFINITO.equals(parte(d, 1, ivaPerDocumento)) || NON_DEFINITO.equals(parte(d, 2, ivaPerDocumento))).count();
            return new GruppoCausaleDocumentoResponse(entry.getKey(), parti[0], parti[1], parti[2],
                docs.size(), bloccati, totale, valuta(docs), fingerprint(docs, ivaPerDocumento), suggerita == null ? null : suggerita.getId(),
                suggerita == null ? null : suggerita.getCodice(), esempi, blocchi);
        }).toList();
    }

    @Transactional(readOnly = true)
    public AnteprimaConfigurazioneCausaleResponse anteprima(AnteprimaConfigurazioneCausaleRequest request) {
        CausaleContabile causale = causali.findById(request.causaleId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Causale non trovata."));
        if (causale.getVersione() != request.versioneCausale()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La causale è stata modificata. Aggiornare l'anteprima.");
        }
        if (!causale.isAttiva()) throw new ResponseStatusException(HttpStatus.CONFLICT, "La causale è disattivata.");
        Map<Long, RegistrazioneIva> ivaPerDocumento = registrazioniIva.findAllByOrderByDataRegistrazioneDescIdDesc()
            .stream().collect(Collectors.toMap(r -> r.getDocumento().getId(), r -> r, (a, b) -> a));
        List<DocumentoAmministrativo> docs = documenti.findAllByOrderByDataDocumentoDescIdDesc().stream()
            .filter(d -> d.getStato() != DocumentoAmministrativo.Stato.ARCHIVIATO)
            .filter(d -> chiave(d, ivaPerDocumento).equals(request.chiaveGruppo())).toList();
        if (docs.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Il gruppo non esiste più o è cambiato.");
        if (docs.size() != request.documentiAttesi())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Il numero di documenti del gruppo è cambiato. Aggiornare l'elenco prima di proseguire.");
        if (!fingerprint(docs, ivaPerDocumento).equals(request.fingerprintGruppo()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "I documenti o la classificazione IVA del gruppo sono cambiati. Aggiornare l'anteprima.");
        String tipo = docs.get(0).getTipo().name();
        if (!causale.getTipoDocumento().name().equals(tipo)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "La causale non è compatibile con il tipo documento.");
        }

        List<String> blocchi = new ArrayList<>();
        List<String> conti = new ArrayList<>();
        if (NON_DEFINITO.equals(parte(docs.get(0), 1, ivaPerDocumento)))
            blocchi.add("Direzione non confermata: nessuna proposta contabile può essere applicata.");
        if (NON_DEFINITO.equals(parte(docs.get(0), 2, ivaPerDocumento)) || "MULTIPLO".equals(parte(docs.get(0), 2, ivaPerDocumento)))
            blocchi.add("Trattamento IVA assente o non univoco: completare la revisione fiscale.");
        for (RigaCausaleContabile riga : causale.getRighe()) {
            ContoContabile conto = riga.getConto();
            conti.add(riga.getNumeroRiga() + ". " + conto.getCodice() + " · " + conto.getDescrizione()
                + " · " + riga.getVerso() + " · " + riga.getFonteImporto());
            if (!conto.isAttivo() || !conto.isMovimentabile()) blocchi.add("Conto " + conto.getCodice() + " non attivo o non movimentabile.");
            if (conto.getTipoPartitario() != TipoPartitarioConto.NESSUNO && !riga.isAssociaAnagraficaDocumento())
                blocchi.add("Il conto " + conto.getCodice() + " richiede l'associazione al partitario.");
            if (conto.getTipoPartitario() == TipoPartitarioConto.NESSUNO && riga.isAssociaAnagraficaDocumento())
                blocchi.add("Il conto " + conto.getCodice() + " non prevede un partitario.");
            if (conto.getTipoPartitario() != TipoPartitarioConto.NESSUNO
                && docs.stream().anyMatch(d -> d.getAnagrafica() == null))
                blocchi.add("Almeno un documento non ha un'anagrafica per il partitario.");
        }
        Set<Long> bloccatiDocumenti = new HashSet<>();
        long giaCollegati = docs.stream().filter(d ->
            primaNota.findFirstByDocumentoIdAndStornoDiIsNullOrderByIdDesc(d.getId()).isPresent()).peek(d -> bloccatiDocumenti.add(d.getId())).count();
        if (giaCollegati > 0) blocchi.add(giaCollegati + " documenti hanno già una prima nota collegata.");
        docs.stream().filter(d -> d.getTotale() == null).forEach(d -> bloccatiDocumenti.add(d.getId()));
        if (docs.stream().anyMatch(d -> d.getTotale() == null)) blocchi.add("Importo totale mancante su uno o più documenti.");
        if (causale.getRighe().stream().anyMatch(r -> r.getConto().getTipoPartitario() != TipoPartitarioConto.NESSUNO
            && r.isAssociaAnagraficaDocumento())) {
            docs.stream().filter(d -> d.getAnagrafica() == null).forEach(d -> bloccatiDocumenti.add(d.getId()));
        }
        if (docs.stream().anyMatch(d -> !chiave(d, ivaPerDocumento).equals(request.chiaveGruppo()))) blocchi.add("Il gruppo è cambiato durante la verifica.");

        Map<Long, PropostaContabileService.SimulazionePropostaContabile> simulazioni = docs.stream()
            .collect(Collectors.toMap(DocumentoAmministrativo::getId,
                d -> simulatore.simulaBozza(d.getId(), causale.getId())));
        simulazioni.forEach((id, esito) -> { if (!esito.quadrata()) bloccatiDocumenti.add(id); });
        long quadrati = simulazioni.values().stream().filter(PropostaContabileService.SimulazionePropostaContabile::quadrata).count();
        long nonQuadrati = docs.size() - quadrati;
        if (nonQuadrati > 0) blocchi.add(nonQuadrati + " documenti non superano la simulazione contabile individuale.");
        BigDecimal dareAggregato = simulazioni.values().stream().map(PropostaContabileService.SimulazionePropostaContabile::dare)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal avereAggregato = simulazioni.values().stream().map(PropostaContabileService.SimulazionePropostaContabile::avere)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        List<String> quadrature = docs.stream().limit(3).map(d -> {
            var esito = simulazioni.get(d.getId());
            return d.getDataDocumento() + " · Dare " + esito.dare().toPlainString()
                + " / Avere " + esito.avere().toPlainString()
                + " · " + (esito.quadrata() ? "quadrato" : "bloccato: " + esito.blocchi().stream().findFirst().orElse("verifica richiesta"));
        }).toList();

        BigDecimal totale = docs.stream().map(DocumentoAmministrativo::getTotale)
            .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<String> esempi = docs.stream().limit(3).map(d ->
            d.getDataDocumento() + " · " + (d.getTotale() == null ? "importo assente" : d.getTotale().toPlainString() + " " + d.getValuta()))
            .toList();
        List<String> effetti = List.of(
            "Prima nota: " + docs.size() + " bozze potenziali; nessuna scrittura viene creata da questa anteprima.",
            "IVA: nessuna registrazione, validazione o liquidazione viene modificata.",
            "Partitari: nessuna partita viene aperta; l'anagrafica viene solo verificata per compatibilità.",
            "Quadratura: simulazione effettiva delle fonti importo e del pareggio Dare/Avere eseguita separatamente per ogni documento, senza salvataggio.",
            "Autocontabilizzazione: disattivata nella proposta; la causale esistente non viene modificata."
        );
        long idonei = docs.size() - bloccatiDocumenti.size();
        return new AnteprimaConfigurazioneCausaleResponse(request.chiaveGruppo(), docs.size(), idonei,
            bloccatiDocumenti.size(), totale, valuta(docs), causale.getId(), causale.getCodice(),
            causale.getVersione(), (int) quadrati, (int) nonQuadrati, dareAggregato, avereAggregato,
            quadrature, false, conti, esempi, effetti, blocchi, blocchi.isEmpty());
    }

    private String chiave(DocumentoAmministrativo d, Map<Long, RegistrazioneIva> ivaPerDocumento) {
        return d.getTipo().name() + "|" + parte(d, 1, ivaPerDocumento) + "|" + parte(d, 2, ivaPerDocumento);
    }

    private String parte(DocumentoAmministrativo d, int index, Map<Long, RegistrazioneIva> ivaPerDocumento) {
        RegistrazioneIva registrazione = ivaPerDocumento.get(d.getId());
        if (registrazione != null) {
            if (registrazione.getStato() != com.example.gestionale_auto.iva.model.StatoRegistrazioneIva.VALIDATA
                && registrazione.getStato() != com.example.gestionale_auto.iva.model.StatoRegistrazioneIva.CONTABILIZZATA)
                return NON_DEFINITO;
            if (index == 1) return registrazione.getDirezione() == null
                ? NON_DEFINITO : registrazione.getDirezione().name();
            Set<String> trattamentiIva = registrazione.getRighe().stream()
                .map(r -> r.getTrattamento() == null ? NON_DEFINITO : r.getTrattamento().name())
                .filter(v -> !NON_DEFINITO.equals(v)).collect(Collectors.toCollection(TreeSet::new));
            if (trattamentiIva.isEmpty()) return NON_DEFINITO;
            return trattamentiIva.size() == 1 ? trattamentiIva.iterator().next() : "MULTIPLO";
        }
        JsonNode snapshot = leggiSnapshot(d);
        if (index == 1) {
            String direction = trova(snapshot, Set.of("direzioneConfermata", "directionConfirmed"));
            return "ACQUISTO".equals(direction) || "VENDITA".equals(direction) ? direction : NON_DEFINITO;
        }
        Set<String> valori = new TreeSet<>();
        raccogliTrattamenti(snapshot, valori);
        valori.remove(NON_DEFINITO);
        if (valori.isEmpty()) return NON_DEFINITO;
        return valori.size() == 1 ? valori.iterator().next() : "MULTIPLO";
    }

    private JsonNode leggiSnapshot(DocumentoAmministrativo d) {
        if (d.getDatiEstratti() == null || d.getDatiEstratti().isBlank()) return mapper.createObjectNode();
        try { return mapper.readTree(d.getDatiEstratti()); }
        catch (Exception ignored) { return mapper.createObjectNode(); }
    }

    private String trova(JsonNode node, Set<String> keys) {
        if (node == null || node.isMissingNode()) return null;
        if (node.isObject()) {
            var fields = node.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                if (keys.contains(field.getKey()) && field.getValue().isTextual())
                    return field.getValue().asText().toUpperCase(Locale.ROOT);
                String nested = trova(field.getValue(), keys);
                if (nested != null) return nested;
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                String nested = trova(child, keys);
                if (nested != null) return nested;
            }
        }
        return null;
    }

    private void raccogliTrattamenti(JsonNode node, Set<String> out) {
        if (node == null || node.isMissingNode()) return;
        if (node.isObject()) {
            var fields = node.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                if ("trattamento".equalsIgnoreCase(field.getKey()) && field.getValue().isTextual())
                    out.add(field.getValue().asText().toUpperCase(Locale.ROOT));
                raccogliTrattamenti(field.getValue(), out);
            }
        } else if (node.isArray()) for (JsonNode child : node) raccogliTrattamenti(child, out);
    }


    private String fingerprint(List<DocumentoAmministrativo> docs, Map<Long, RegistrazioneIva> ivaPerDocumento) {
        String canonical = docs.stream().sorted(Comparator.comparing(DocumentoAmministrativo::getId))
            .map(d -> {
                RegistrazioneIva iva = ivaPerDocumento.get(d.getId());
                String ivaState = iva == null ? "NO_IVA" : String.valueOf(iva.getStato()) + "|"
                    + String.valueOf(iva.getDirezione()) + "|"
                    + iva.getRighe().stream().map(r -> String.valueOf(r.getTrattamento()))
                        .sorted().collect(Collectors.joining(","));
                return d.getId() + "|" + d.getModificatoIl() + "|" + d.getStato() + "|"
                    + d.getDataDocumento() + "|" + d.getTotale() + "|"
                    + (d.getAnagrafica() == null ? null : d.getAnagrafica().getId()) + "|" + ivaState;
            }).collect(Collectors.joining("\n"));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 non disponibile", ex);
        }
    }

    private String valuta(List<DocumentoAmministrativo> docs) {
        return docs.stream().map(DocumentoAmministrativo::getValuta).filter(Objects::nonNull)
            .distinct().count() == 1 ? docs.get(0).getValuta() : "MISTA";
    }
}
