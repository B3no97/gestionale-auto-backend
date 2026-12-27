package com.example.gestionale_auto.audit.service;

import com.example.gestionale_auto.VectoBuildInfo;
import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.repository.AnagraficaAmministrativaRepository;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import com.example.gestionale_auto.contabilita.model.PrimaNota;
import com.example.gestionale_auto.contabilita.model.StatoPrimaNota;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.iva.model.OperazioneMargineIva;
import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;
import com.example.gestionale_auto.iva.repository.OperazioneMargineIvaRepository;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

@Service
@RequiredArgsConstructor
public class AuditAnomalieService {
    private final DocumentoAmministrativoRepository documenti;
    private final ImportazioneDocumentaleRepository importazioni;
    private final RegistrazioneIvaRepository registrazioniIva;
    private final PrimaNotaRepository primaNota;
    private final OperazioneMargineIvaRepository operazioniMargine;
    private final AnagraficaAmministrativaRepository anagrafiche;
    private final AutoRepository autoRepository;
    private final ObjectMapper mapper;

    @Transactional(readOnly = true)
    public Map<String, Object> analizza(LocalDate dal, LocalDate al) {
        if (dal == null || al == null || dal.isAfter(al))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Intervallo audit non valido.");
        List<DocumentoAmministrativo> docs = documenti.findAllByDataDocumentoBetweenAndStatoNotOrderByDataDocumentoAscIdAsc(
            dal, al, DocumentoAmministrativo.Stato.ARCHIVIATO);
        List<RegistrazioneIva> iva = registrazioniIva.findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(dal, al);
        List<Long> documentoIds = docs.stream().map(DocumentoAmministrativo::getId).filter(Objects::nonNull).toList();
        List<RegistrazioneIva> ivaCollegate = documentoIds.isEmpty() ? List.of() : registrazioniIva.findAllByDocumentoIdIn(documentoIds);
        List<PrimaNota> note = primaNota.findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(dal, al);
        List<PrimaNota> noteCollegate = documentoIds.isEmpty() ? List.of() : primaNota.findAllByDocumentoIdIn(documentoIds);
        List<OperazioneMargineIva> margine = operazioniMargine.findAllByDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(dal, al);
        List<OperazioneMargineIva> margineCollegate = documentoIds.isEmpty() ? List.of() : operazioniMargine.findAllByDocumentoIdIn(documentoIds);
        List<Auto> autos = autoRepository.findAll();
        List<AnagraficaAmministrativa> anag = anagrafiche.findAllByOrderByDenominazioneAsc();
        Map<Long, RegistrazioneIva> ivaPerDocumento = new HashMap<>();
        ivaCollegate.forEach(r -> { if (r.getDocumento() != null) ivaPerDocumento.put(r.getDocumento().getId(), r); });
        Map<Long, List<PrimaNota>> notePerDocumento = new HashMap<>();
        noteCollegate.forEach(p -> { if (p.getDocumento() != null) notePerDocumento.computeIfAbsent(p.getDocumento().getId(), k -> new ArrayList<>()).add(p); });
        Set<Long> documentiMargine = new HashSet<>();
        margineCollegate.forEach(m -> { if (m.getDocumento() != null) documentiMargine.add(m.getDocumento().getId()); });

        List<Map<String, Object>> anomalie = new ArrayList<>();
        List<Long> venditeSenzaControparte = docs.stream()
            .filter(d -> d.getTipo() == DocumentoAmministrativo.Tipo.FATTURA_VENDITA
                && (d.getAnagrafica() == null
                    || !Set.of(AnagraficaAmministrativa.Ruolo.CLIENTE, AnagraficaAmministrativa.Ruolo.ENTRAMBI)
                        .contains(d.getAnagrafica().getRuolo())))
            .map(DocumentoAmministrativo::getId).toList();
        add(anomalie, "P0", "VENDITE_SENZA_CONTROPARTE", venditeSenzaControparte.size(),
            "Fatture di vendita prive di anagrafica cliente; revisione IVA e chiusura periodo devono restare bloccate.",
            venditeSenzaControparte);

        List<Long> senzaIva = new ArrayList<>();
        List<Long> senzaContabilita = new ArrayList<>();
        List<Long> senzaPartitario = new ArrayList<>();
        List<Long> n5SenzaMargine = new ArrayList<>();
        for (DocumentoAmministrativo d : docs) {
            if (!fiscale(d.getTipo())) continue;
            RegistrazioneIva registrazioneCollegata = ivaPerDocumento.get(d.getId());
            if (registrazioneCollegata == null) senzaIva.add(d.getId());
            List<PrimaNota> linked = notePerDocumento.getOrDefault(d.getId(), List.of());
            List<PrimaNota> posted = linked.stream().filter(p -> p.getStato() == StatoPrimaNota.CONTABILIZZATA).toList();
            if (posted.isEmpty()) senzaContabilita.add(d.getId());
            boolean partita = d.getAnagrafica() != null && posted.stream()
                .flatMap(p -> p.getRighe().stream())
                .anyMatch(r -> r.getAnagrafica() != null
                    && d.getAnagrafica().getId().equals(r.getAnagrafica().getId())
                    && r.getConto() != null
                    && ((d.getTipo() == DocumentoAmministrativo.Tipo.FATTURA_VENDITA
                            && r.getConto().getTipoPartitario() == com.example.gestionale_auto.contabilita.model.TipoPartitarioConto.CLIENTE)
                        || (d.getTipo() == DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
                            && r.getConto().getTipoPartitario() == com.example.gestionale_auto.contabilita.model.TipoPartitarioConto.FORNITORE)
                        || (d.getTipo() != DocumentoAmministrativo.Tipo.FATTURA_VENDITA
                            && d.getTipo() != DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
                            && r.getConto().getTipoPartitario() != com.example.gestionale_auto.contabilita.model.TipoPartitarioConto.NESSUNO)));
            if (!partita) senzaPartitario.add(d.getId());
            if (contieneN5(d.getDatiEstratti()) && !documentiMargine.contains(d.getId())) n5SenzaMargine.add(d.getId());
        }
        add(anomalie, "P0", "DOCUMENTI_SENZA_REGISTRAZIONE_IVA", senzaIva.size(),
            "Documenti fiscali non raccordati a una registrazione IVA persistente.", senzaIva);
        add(anomalie, "P0", "DOCUMENTI_SENZA_PRIMA_NOTA", senzaContabilita.size(),
            "Documenti fiscali senza scrittura di prima nota contabilizzata collegata.", senzaContabilita);
        add(anomalie, "P0", "DOCUMENTI_SENZA_PARTITARIO_CONTROPARTE", senzaPartitario.size(),
            "Documenti fiscali senza riga di partitario cliente/fornitore collegata alla controparte della prima nota.", senzaPartitario);
        add(anomalie, "P0", "N5_NON_ALIMENTA_REGISTRO_MARGINE", n5SenzaMargine.size(),
            "Documenti con Natura N5 senza operazione di margine collegata. Non generare movimenti automatici senza veicolo e prove.",
            n5SenzaMargine);

        long registrate = importazioni.countByStato(ImportazioneDocumentale.Stato.REGISTRATA);
        long archiviate = importazioni.countByStato(ImportazioneDocumentale.Stato.ARCHIVIATA);
        long inCoda = importazioni.countByStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
        long errori = importazioni.countByStato(ImportazioneDocumentale.Stato.ERRORE);
        add(anomalie, "INFO", "CODA_IMPORTAZIONI_SEPARATA_DA_STORICO", registrate + archiviate,
            "Le importazioni registrate/archiviate sono storico, non lavoro pendente. La coda operativa espone solo DA_REVISIONARE ed ERRORE.",
            List.of());

        long clienti = anag.stream().filter(a -> a.getRuolo() == AnagraficaAmministrativa.Ruolo.CLIENTE
            || a.getRuolo() == AnagraficaAmministrativa.Ruolo.ENTRAMBI).count();
        long fornitori = anag.stream().filter(a -> a.getRuolo() == AnagraficaAmministrativa.Ruolo.FORNITORE
            || a.getRuolo() == AnagraficaAmministrativa.Ruolo.ENTRAMBI).count();
        if (clienti == 0 && fornitori > 0) add(anomalie, "P1", "ANAGRAFICHE_SOLO_FORNITORI", fornitori,
            "Nessuna anagrafica con ruolo cliente/entrambi: verificare la controparte della vendita e completare il censimento.", List.of());

        long contabilizzate = note.stream().filter(p -> p.getStato() == StatoPrimaNota.CONTABILIZZATA).count();
        if (contabilizzate == 0) add(anomalie, "P0", "CONTABILITA_SENZA_SCRITTURE_CONTABILIZZATE", 0,
            "Nel periodo non risultano scritture contabilizzate: la chiusura è bloccata.", List.of());

        LocalDate primaAuto = autos.stream().map(Auto::getDataAcquisto).filter(Objects::nonNull).min(LocalDate::compareTo).orElse(null);
        LocalDate ultimaFattura = docs.stream().map(DocumentoAmministrativo::getDataDocumento).filter(Objects::nonNull).max(LocalDate::compareTo).orElse(null);
        if (primaAuto != null && ultimaFattura != null && ultimaFattura.isBefore(primaAuto)) {
            add(anomalie, "P1", "DISALLINEAMENTO_DATE_DOCUMENTI_VEICOLI", 1,
                "Le date dei documenti precedono la prima data di acquisto veicolo censita. Verificare periodo, documenti mancanti e data registrata; nessun raccordo è inferito.",
                List.of());
        }

        Instant protocolloIvaCutoff = Instant.parse("2026-12-27T12:15:01Z");
        long registrazioniIvaProtocollate = iva.stream().filter(r -> r.getRegistroProtocollo() != null
            && r.getAnnoProtocollo() != null && r.getNumeroProtocollo() != null).count();
        long registrazioniIvaNonValidateSenzaProtocollo = iva.stream()
            .filter(r -> r.getStato() == StatoRegistrazioneIva.DA_VERIFICARE)
            .filter(r -> r.getRegistroProtocollo() == null || r.getAnnoProtocollo() == null || r.getNumeroProtocollo() == null)
            .count();
        long protocolliIvaMancantiStorici = iva.stream()
            .filter(r -> r.getStato() == StatoRegistrazioneIva.VALIDATA || r.getStato() == StatoRegistrazioneIva.CONTABILIZZATA)
            .filter(r -> r.getRegistroProtocollo() == null || r.getAnnoProtocollo() == null || r.getNumeroProtocollo() == null)
            .filter(r -> r.getModificatoIl() == null || r.getModificatoIl().isBefore(protocolloIvaCutoff)).count();
        long protocolliIvaMancantiRecenti = iva.stream()
            .filter(r -> r.getStato() == StatoRegistrazioneIva.VALIDATA || r.getStato() == StatoRegistrazioneIva.CONTABILIZZATA)
            .filter(r -> r.getRegistroProtocollo() == null || r.getAnnoProtocollo() == null || r.getNumeroProtocollo() == null)
            .filter(r -> r.getModificatoIl() != null && !r.getModificatoIl().isBefore(protocolloIvaCutoff)).count();

        Map<String, Object> protocolloImplementato = new LinkedHashMap<>();
        protocolloImplementato.put("ambito", "IVA_REGISTRI");
        protocolloImplementato.put("severita", "INFO");
        protocolloImplementato.put("codice", "PROGRESSIVI_REGISTRI_IVA_IMPLEMENTATI");
        protocolloImplementato.put("statoFunzione", "IMPLEMENTATA");
        protocolloImplementato.put("conteggio", 1);
        protocolloImplementato.put("messaggio", "Progressivi annuali distinti per acquisti, vendite e margine: assegnazione transazionale alla validazione, mantenuti su annullo/storno e mai riutilizzati. La presenza della funzione non implica la numerazione retroattiva dello storico.");
        protocolloImplementato.put("documentoIds", List.of());
        anomalie.add(protocolloImplementato);

        Map<String, Object> protocolloStorico = new LinkedHashMap<>();
        protocolloStorico.put("ambito", "IVA_REGISTRI");
        protocolloStorico.put("severita", protocolliIvaMancantiStorici > 0 ? "P2" : "INFO");
        protocolloStorico.put("codice", "PROTOCOLLI_IVA_STORICI_MANCANTI");
        protocolloStorico.put("statoFunzione", "IMPLEMENTATA");
        protocolloStorico.put("conteggio", protocolliIvaMancantiStorici);
        protocolloStorico.put("registrazioniIvaProtocollate", registrazioniIvaProtocollate);
        protocolloStorico.put("registrazioniIvaNonValidateSenzaProtocollo", registrazioniIvaNonValidateSenzaProtocollo);
        protocolloStorico.put("messaggio", "Registrazioni VALIDATE/CONTABILIZZATE senza progressivo e modificate prima del rilascio (o con timestamp assente): numeri non retroassegnati intenzionalmente. Le bozze DA_VERIFICARE senza protocollo sono conteggiate separatamente e non sono un errore.");
        protocolloStorico.put("documentoIds", List.of());
        anomalie.add(protocolloStorico);

        add(anomalie, protocolliIvaMancantiRecenti > 0 ? "P1" : "INFO",
            "PROTOCOLLI_IVA_MANCANTI_POST_IMPLEMENTAZIONE", protocolliIvaMancantiRecenti,
            "Registrazioni create dopo l'introduzione dei progressivi ma prive di protocollo: possibile mismatch di build/runtime o anomalia di assegnazione; verificare versione backend prima di intervenire.",
            List.of());

        add(anomalie, "P2", "PROTOCOLLO_DOCUMENTALE_PROGRESSIVO_NON_IMPLEMENTATO", 1,
            "Il protocollo documentale generale (archivio documenti) è distinto dai progressivi dei registri IVA e non è incluso nell'implementazione IVA.", List.of());
        add(anomalie, "P1", "RIMANENZE_NON_RICONCILIATE", autos.size(),
            "Le rimanenze veicoli non sono ancora riconciliate con contabilità e inventario valorizzato.", List.of());
        add(anomalie, "P1", "RUOLI_AUDIT_EXPORT_CONSERVAZIONE_INCOMPLETI", 1,
            "Autorizzazioni granulari, audit centralizzato delle operazioni, export controllato e policy di conservazione non risultano completi.", List.of());

        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("documenti", docs.size()); counts.put("registrazioniIva", iva.size());
        counts.put("primeNote", note.size()); counts.put("primeNoteContabilizzate", contabilizzate);
        counts.put("operazioniMargine", margine.size()); counts.put("veicoli", autos.size());
        counts.put("anagrafiche", anag.size()); counts.put("anagraficheClienti", clienti);
        counts.put("anagraficheFornitori", fornitori); counts.put("importazioniInCoda", inCoda);
        counts.put("importazioniInErrore", errori); counts.put("importazioniRegistrateStorico", registrate);
        counts.put("importazioniArchiviateStorico", archiviate);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("dal", dal); result.put("al", al); result.put("statoAudit", "COMPLETATO");
        result.put("versioneEndpoint", VectoBuildInfo.VERSION);
        result.put("apiVersionCorrente", VectoBuildInfo.VERSION);
        result.put("versioneContratto", VectoBuildInfo.VERSION);
        result.put("versioneGateCampioneT3", VectoBuildInfo.VERSION);
        String backendCommit = primoValoreAmbiente("VECTO_BUILD_COMMIT", "RENDER_GIT_COMMIT", "GIT_COMMIT");
        String backendBuildVersion = primoValoreAmbiente("VECTO_BUILD_VERSION", "RENDER_SERVICE_ID");
        Map<String, Object> build = new LinkedHashMap<>();
        build.put("commit", backendCommit);
        build.put("versione", backendBuildVersion);
        build.put("fonteCommit", backendCommit.equals("unknown") ? "NON_ESPOSTA_DAL_RUNTIME" : "ENV_RUNTIME");
        result.put("build", build);
        result.put("backendCommit", backendCommit);
        result.put("backendBuildVersion", backendBuildVersion);
        result.put("endpoint", "/api/audit/anomalie");
        result.put("autenticazioneRichiesta", true);
        result.put("solaLettura", true); result.put("anomalie", anomalie); result.put("conteggi", counts);
        result.put("nota", "Audit applicativo read-only: non legge direttamente TiDB e non modifica documenti, IVA, contabilità o veicoli.");
        return result;
    }

    private String primoValoreAmbiente(String... nomi) {
        for (String nome : nomi) {
            String valore = System.getenv(nome);
            if (valore != null && !valore.isBlank()) return valore.trim();
        }
        return "unknown";
    }

    private boolean fiscale(DocumentoAmministrativo.Tipo tipo) {
        return tipo == DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO || tipo == DocumentoAmministrativo.Tipo.FATTURA_VENDITA
            || tipo == DocumentoAmministrativo.Tipo.NOTA_CREDITO || tipo == DocumentoAmministrativo.Tipo.NOTA_DEBITO;
    }

    private boolean contieneN5(String json) {
        if (json == null || json.isBlank()) return false;
        try {
            JsonNode root = mapper.readTree(json);
            JsonNode summaries = root.path("riepiloghiIva");
            if (!summaries.isArray()) summaries = root.path("campiDocumento").path("riepiloghiIva");
            if (!summaries.isArray()) summaries = root.path("campiDocumento").path("datiBeniServiziCompleti").path("DatiRiepilogo");
            for (JsonNode row : summaries) if ("N5".equalsIgnoreCase(row.path("natura").asText(row.path("Natura").asText("")))) return true;
        } catch (Exception ignored) { }
        return false;
    }

    private void add(List<Map<String, Object>> target, String severity, String code, long count, String message, List<Long> ids) {
        Map<String, Object> item = new LinkedHashMap<>();
        boolean contabileFuoriAmbitoIva = Set.of(
            "DOCUMENTI_SENZA_PRIMA_NOTA",
            "DOCUMENTI_SENZA_PARTITARIO_CONTROPARTE",
            "CONTABILITA_SENZA_SCRITTURE_CONTABILIZZATE"
        ).contains(code);
        boolean protocolloDocumentale = "PROTOCOLLO_DOCUMENTALE_PROGRESSIVO_NON_IMPLEMENTATO".equals(code);
        item.put("ambito", contabileFuoriAmbitoIva ? "CONTABILITA"
            : protocolloDocumentale ? "DOCUMENTALE_GENERALE" : "IVA_DOCUMENTALE");
        item.put("severita", contabileFuoriAmbitoIva ? "P2" : severity);
        item.put("severitaAuditGenerale", severity);
        item.put("codice", code); item.put("conteggio", count);
        item.put("messaggio", message); item.put("documentoIds", ids);
        target.add(item);
    }
}
