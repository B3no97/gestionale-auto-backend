package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.exception.NotFoundException;
import com.example.gestionale_auto.iva.dto.RegistrazioneIvaResponse;
import com.example.gestionale_auto.iva.dto.RigaRegistrazioneIvaResponse;
import com.example.gestionale_auto.iva.dto.AggiornaRegistrazioneIvaRequest;
import com.example.gestionale_auto.iva.dto.RigaRegistrazioneIvaRequest;
import com.example.gestionale_auto.iva.dto.EventoRegistrazioneIvaResponse;
import com.example.gestionale_auto.iva.model.EventoRegistrazioneIva;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;
import com.example.gestionale_auto.iva.model.StatoLiquidazionePeriodicaIva;
import com.example.gestionale_auto.iva.model.TrattamentoRigaIva;
import com.example.gestionale_auto.iva.repository.EventoRegistrazioneIvaRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import com.example.gestionale_auto.iva.model.RigaRegistrazioneIva;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import com.example.gestionale_auto.iva.repository.LiquidazionePeriodicaIvaRepository;
import com.example.gestionale_auto.iva.repository.OperazioneMargineIvaRepository;
import com.example.gestionale_auto.iva.repository.MovimentoF24Repository;
import com.example.gestionale_auto.iva.repository.LiquidazioneMargineGlobaleRepository;
import com.example.gestionale_auto.iva.model.StatoLiquidazioneMargineGlobale;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.contabilita.model.StatoPrimaNota;
import com.example.gestionale_auto.iva.model.StatoOperazioneMargineIva;
import com.example.gestionale_auto.iva.model.StatoMovimentoF24;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RegistrazioneIvaService {
    private final DocumentoAmministrativoRepository documenti;
    private final RegistrazioneIvaRepository registrazioni;
    private final ObjectMapper objectMapper;
    private final EventoRegistrazioneIvaRepository eventi;
    private final LiquidazionePeriodicaIvaRepository liquidazioniPeriodiche;
    private final OperazioneMargineIvaRepository operazioniMargine;
    private final MovimentoF24Repository movimentiF24;
    private final PrimaNotaRepository primeNote;
    private final LiquidazioneMargineGlobaleRepository liquidazioniMargine;

    @Autowired
    private ProtocolloIvaService protocolli;

    @Autowired
    private ApprovazioneAggregataIvaService approvazioneAggregataIvaService;

    @Transactional(readOnly = true)
    public List<RegistrazioneIvaResponse> elenco() {
        return registrazioni.findAllByOrderByDataRegistrazioneDescIdDesc().stream()
            .map(this::risposta)
            .toList();
    }

    @Transactional(readOnly = true)
    public RegistrazioneIvaResponse perDocumento(Long documentoId) {
        return registrazioni.findByDocumentoId(documentoId)
            .map(this::risposta)
            .orElseThrow(() -> new NotFoundException("Registrazione IVA non trovata per il documento: " + documentoId));
    }

    @Transactional
    public RegistrazioneIvaResponse creaBozzaDaDocumento(Long documentoId) {
        DocumentoAmministrativo documento = documenti.findById(documentoId)
            .orElseThrow(() -> new NotFoundException("Documento non trovato: " + documentoId));
        if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO
                && registrazioni.findByDocumentoId(documentoId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Documento archiviato: ripristinarlo prima di creare una bozza IVA.");
        }

        return registrazioni.findByDocumentoId(documentoId)
            .map(this::risposta)
            .orElseGet(() -> {
                verificaPeriodoNonChiuso(documento.getDataDocumento());
                return creaDaSnapshot(documento);
            });
    }

    @Transactional
    public RegistrazioneIvaResponse creaBozzaManuale(Long documentoId,
            com.example.gestionale_auto.iva.dto.CreaRegistrazioneIvaManualeRequest request) {
        DocumentoAmministrativo documento = documenti.findById(documentoId)
            .orElseThrow(() -> new NotFoundException("Documento non trovato: " + documentoId));
        if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Documento archiviato: ripristinarlo prima di creare una bozza IVA manuale.");
        }
        return registrazioni.findByDocumentoId(documentoId).map(this::risposta).orElseGet(() -> {
            java.time.LocalDate data = request.dataRegistrazione() == null
                ? documento.getDataDocumento() : request.dataRegistrazione();
            verificaPeriodoNonChiuso(data);
            if (request.direzione() == null || request.direzione() == RegistrazioneIva.Direzione.DA_VERIFICARE
                    || request.righe() == null || request.righe().isEmpty() || request.righe().size() > 100) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "La bozza manuale richiede direzione e da 1 a 100 righe IVA.");
            }
            String tipo = request.tipoDocumentoXml() == null ? "" : request.tipoDocumentoXml().trim().toUpperCase();
            boolean notaCredito = "TD04".equals(tipo) || "TD08".equals(tipo)
                || documento.getTipo() == DocumentoAmministrativo.Tipo.NOTA_CREDITO;
            boolean notaDebito = "TD05".equals(tipo) || "TD09".equals(tipo)
                || documento.getTipo() == DocumentoAmministrativo.Tipo.NOTA_DEBITO;
            if (notaCredito && notaDebito) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Tipo documento nota credito/debito ambiguo.");
            RegistrazioneIva registrazione = new RegistrazioneIva();
            registrazione.setDocumento(documento);
            registrazione.setDataRegistrazione(data);
            registrazione.setValuta(documento.getValuta() == null ? "EUR" : documento.getValuta());
            registrazione.setDirezione(request.direzione());
            registrazione.setTipoDocumentoXml(tipo.isBlank() ? null : tipo);
            List<String> avvisi = new ArrayList<>();
            int expected = 0;
            for (RigaRegistrazioneIvaRequest r : request.righe()) {
                expected++;
                if (r.numeroRiga() == null || r.numeroRiga() != expected
                        || r.imponibile() == null || r.imposta() == null
                        || r.imponibile().scale() > 2 || r.imposta().scale() > 2
                        || (r.aliquotaIva() == null && (r.natura() == null || r.natura().isBlank()))
                        || (r.aliquotaIva() != null && r.aliquotaIva().signum() > 0
                            && r.natura() != null && !r.natura().isBlank())) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Riga manuale " + expected + ": numerazione, aliquota/natura o importi non validi.");
                }
                if (notaCredito && (r.imponibile().signum() > 0 || r.imposta().signum() > 0)) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Le righe di una nota credito manuale devono avere imponibile e imposta con segno negativo.");
                }
                if (notaDebito && (r.imponibile().signum() < 0 || r.imposta().signum() < 0)) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Le righe di una nota debito manuale devono avere imponibile e imposta con segno positivo.");
                }
                if (!notaCredito && !notaDebito && (r.imponibile().signum() < 0 || r.imposta().signum() < 0)) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Per una fattura ordinaria gli importi manuali non possono essere negativi.");
                }
                if (r.percentualeDetraibilita() != null
                        && (r.percentualeDetraibilita().signum() < 0
                            || r.percentualeDetraibilita().compareTo(new BigDecimal("100")) > 0
                            || r.percentualeDetraibilita().scale() > 2)) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Detraibilità manuale fuori dall'intervallo 0-100 alla riga " + expected + ".");
                }
                RigaRegistrazioneIva row = new RigaRegistrazioneIva();
                row.setNumeroRiga(expected);
                row.setAliquotaIva(r.aliquotaIva());
                row.setNatura(r.natura());
                row.setImponibile(r.imponibile());
                row.setImposta(r.imposta());
                row.setEsigibilitaIva(r.esigibilitaIva());
                row.setRiferimentoNormativo(r.riferimentoNormativo());
                row.setTrattamento(r.trattamento() == null
                    ? TrattamentoRigaIva.DA_VERIFICARE : r.trattamento());
                row.setPercentualeDetraibilita(r.percentualeDetraibilita());
                row.setDatiOriginali("{\"origine\":\"INSERIMENTO_MANUALE\",\"motivo\":\""
                    + (request.motivo() == null ? "" : request.motivo().replace("\\", "\\\\").replace("\"", "\\\""))
                    + "\"}");
                registrazione.aggiungiRiga(row);
            }
            avvisi.add("Righe IVA inserite manualmente: confrontare con documento originale e motivare ogni correzione.");
            if ("TD02".equals(tipo) || "TD03".equals(tipo)) {
                avvisi.add("Acconto/anticipo: collegare alla fattura finale prima di liquidare per evitare doppio conteggio.");
            }
            registrazione.setAvvisi(String.join("\n", avvisi));
            registrazione.setStato(StatoRegistrazioneIva.DA_VERIFICARE);
            // Conserva una copia delle righe manuali nello snapshot amministrativo senza sovrascrivere l'XML originale.
            try {
                JsonNode existingSnapshot = documento.getDatiEstratti() == null || documento.getDatiEstratti().isBlank()
                    ? objectMapper.createObjectNode() : objectMapper.readTree(documento.getDatiEstratti());
                com.fasterxml.jackson.databind.node.ObjectNode snapshot = existingSnapshot instanceof com.fasterxml.jackson.databind.node.ObjectNode objectNode
                    ? objectNode : objectMapper.createObjectNode();
                com.fasterxml.jackson.databind.node.ArrayNode manualRows = objectMapper.createArrayNode();
                for (RigaRegistrazioneIvaRequest r : request.righe()) {
                    com.fasterxml.jackson.databind.node.ObjectNode item = objectMapper.createObjectNode();
                    item.put("numeroRiga", r.numeroRiga());
                    if (r.aliquotaIva() != null) item.put("aliquotaIva", r.aliquotaIva()); else item.putNull("aliquotaIva");
                    if (r.natura() != null) item.put("natura", r.natura()); else item.putNull("natura");
                    item.put("imponibile", r.imponibile()); item.put("imposta", r.imposta());
                    if (r.esigibilitaIva() != null) item.put("esigibilitaIva", r.esigibilitaIva());
                    if (r.riferimentoNormativo() != null) item.put("riferimentoNormativo", r.riferimentoNormativo());
                    item.put("origine", "INSERIMENTO_MANUALE");
                    manualRows.add(item);
                }
                snapshot.set("riepiloghiIvaManuali", manualRows);
                snapshot.put("origineRiepiloghiIva", "INSERIMENTO_MANUALE");
                snapshot.put("tipoDocumentoXmlManuale", tipo);
                snapshot.put("direzioneManuale", request.direzione().name());
                BigDecimal totaleCalcolato = request.righe().stream().map(r -> r.imponibile().add(r.imposta()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, java.math.RoundingMode.HALF_UP);
                BigDecimal totaleDichiarato = documento.getTotale();
                BigDecimal differenzaTotale = totaleDichiarato == null ? null
                    : totaleCalcolato.subtract(totaleDichiarato).setScale(2, java.math.RoundingMode.HALF_UP);
                boolean quadraturaCoerente = differenzaTotale != null
                    && differenzaTotale.abs().compareTo(new BigDecimal("0.02")) <= 0;
                ObjectNode campiDocumento = snapshot.path("campiDocumento") instanceof ObjectNode existingFields
                    ? existingFields : objectMapper.createObjectNode();
                ObjectNode quadratura = objectMapper.createObjectNode();
                quadratura.put("coerente", quadraturaCoerente);
                quadratura.put("statoRianalisi", "INSERIMENTO_MANUALE");
                quadratura.put("totaleCalcolato", totaleCalcolato);
                if (totaleDichiarato == null) quadratura.putNull("totaleDichiarato");
                else quadratura.put("totaleDichiarato", totaleDichiarato);
                if (differenzaTotale == null) quadratura.putNull("differenzaTotale");
                else quadratura.put("differenzaTotale", differenzaTotale);
                quadratura.put("tolleranzaDocumentata", "0.02");
                quadratura.set("gruppi", objectMapper.createArrayNode());
                com.fasterxml.jackson.databind.node.ArrayNode anomalie = objectMapper.createArrayNode();
                if (!quadraturaCoerente) anomalie.add("Il totale delle righe IVA manuali non coincide con il totale documento entro 0,02 €.");
                quadratura.set("anomalie", anomalie);
                campiDocumento.set("quadraturaIva", quadratura);
                snapshot.set("campiDocumento", campiDocumento);
                documento.setDatiEstratti(objectMapper.writeValueAsString(snapshot));
                documenti.save(documento);
            } catch (JsonProcessingException e) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Impossibile conservare lo snapshot delle righe IVA manuali.", e);
            }
            RegistrazioneIva salvata = registrazioni.save(registrazione);
            registraEvento(salvata, EventoRegistrazioneIva.Tipo.CREAZIONE_BOZZA,
                "Bozza IVA inserita manualmente. " + (request.motivo() == null ? "" : request.motivo()),
                null, serializza(salvata));
            return risposta(salvata);
        });
    }

    @Transactional
    public RegistrazioneIvaResponse aggiorna(Long id, AggiornaRegistrazioneIvaRequest request) {
        RegistrazioneIva registrazione = registrazioni.findById(id)
            .orElseThrow(() -> new NotFoundException("Registrazione IVA non trovata: " + id));
        verificaPeriodoNonChiuso(registrazione.getDataRegistrazione());
        verificaPeriodoNonChiuso(request.dataRegistrazione());
        if (registrazione.getStato() != StatoRegistrazioneIva.DA_VERIFICARE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Riaprire la registrazione prima di modificarla. Le registrazioni contabilizzate o stornate non sono modificabili.");
        }
        if (request.direzione() == RegistrazioneIva.Direzione.DA_VERIFICARE) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Selezionare la direzione acquisto o vendita.");
        }
        Set<Long> ids = new HashSet<>();
        Set<Integer> numeri = new HashSet<>();
        if (request.righe().size() != registrazione.getRighe().size()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il numero delle righe deve coincidere con i riepiloghi importati. L'aggiunta o rimozione di righe sarà gestita con una funzione dedicata.");
        }
        for (RigaRegistrazioneIvaRequest r : request.righe()) {
            if (r.id() != null && !ids.add(r.id())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Riga IVA duplicata nella richiesta.");
            }
            if (!numeri.add(r.numeroRiga())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Numerazione delle righe IVA duplicata.");
            }
            if (r.aliquotaIva() == null && (r.natura() == null || r.natura().isBlank())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Ogni riga deve indicare un'aliquota IVA oppure una natura.");
            }
            if (r.aliquotaIva() != null && r.aliquotaIva().signum() > 0 && r.natura() != null && !r.natura().isBlank()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Una riga non può avere contemporaneamente aliquota positiva e natura di non imponibilità/esenzione.");
            }
            if (r.imponibile().scale() > 2 || r.imposta().scale() > 2) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Imponibile e imposta devono avere al massimo due decimali.");
            }
        }
        String prima = serializza(registrazione);
        registrazione.setDataRegistrazione(request.dataRegistrazione());
        registrazione.setDirezione(request.direzione());
        for (int i = 0; i < registrazione.getRighe().size(); i++) {
            RigaRegistrazioneIva entity = registrazione.getRighe().get(i);
            RigaRegistrazioneIvaRequest r = request.righe().get(i);
            if (r.id() != null && !r.id().equals(entity.getId())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Le righe devono essere inviate nello stesso ordine della registrazione originale.");
            }
            entity.setNumeroRiga(r.numeroRiga());
            entity.setAliquotaIva(r.aliquotaIva());
            entity.setNatura(r.natura());
            entity.setImponibile(r.imponibile());
            entity.setImposta(r.imposta());
            entity.setEsigibilitaIva(r.esigibilitaIva());
            entity.setRiferimentoNormativo(r.riferimentoNormativo());
            entity.setTrattamento(r.trattamento());
            entity.setPercentualeDetraibilita(r.percentualeDetraibilita());
        }
        RegistrazioneIva salvata = registrazioni.save(registrazione);
        registraEvento(salvata, EventoRegistrazioneIva.Tipo.MODIFICA_DATI, request.motivoModifica(), prima, serializza(salvata));
        return risposta(salvata);
    }

    @Transactional
    public RegistrazioneIvaResponse valida(Long id, String motivo) {
        return validaInterna(id, motivo, false, null, null);
    }

    /**
     * Percorso riservato alla conferma esplicita della singola fattura.
     * L'approvazione è legata allo snapshot corrente e viene registrata nello
     * stesso LONGTEXT amministrativo, senza abilitare l'approvazione aggregata.
     */
    @Transactional
    public void applicaDateDaConfermaSingola(Long id, java.time.LocalDate dataRicezione,
            java.time.LocalDate dataCompetenzaDetrazione) {
        RegistrazioneIva registrazione = registrazioni.findByIdForUpdate(id)
            .orElseThrow(() -> new NotFoundException("Registrazione IVA non trovata: " + id));
        if (dataRicezione != null && dataRicezione.isBefore(registrazione.getDocumento().getDataDocumento())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "La data di ricezione non può precedere la data del documento.");
        }
        if (dataCompetenzaDetrazione != null && dataRicezione != null
                && dataCompetenzaDetrazione.isBefore(dataRicezione)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "La data di competenza della detrazione non può precedere la ricezione.");
        }
        registrazione.setDataRicezione(dataRicezione);
        registrazione.setDataCompetenzaDetrazione(dataCompetenzaDetrazione);
        registrazioni.save(registrazione);
    }

    @Transactional
    RegistrazioneIvaResponse validaDaConfermaSingola(Long id, String motivo) {
        RegistrazioneIva registrazione = registrazioni.findById(id)
            .orElseThrow(() -> new NotFoundException("Registrazione IVA non trovata: " + id));
        if (registrazione.getDocumento() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "La conferma fiscale singola richiede il documento amministrativo collegato.");
        }
        DocumentoAmministrativo documento = documenti.findByIdForUpdate(registrazione.getDocumento().getId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                "Documento collegato non più disponibile."));
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getName() == null || "anonymousUser".equals(authentication.getName())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                "Utente autenticato obbligatorio per la conferma fiscale singola.");
        }
        try {
            JsonNode parsed = objectMapper.readTree(documento.getDatiEstratti());
            if (!(parsed instanceof com.fasterxml.jackson.databind.node.ObjectNode snapshot)
                    || !snapshot.path("revisioneIva").isObject()
                    || !"CONFERMATA_STAGING".equals(snapshot.path("revisioneIva").path("stato").asText())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La revisione della fattura deve essere confermata prima dell'approvazione fiscale singola.");
            }
            String hash = hashSnapshotConfermaSingola(snapshot);
            String utente = authentication.getName();
            String utenteAudit = utente.length() > 150 ? utente.substring(0, 150) : utente;
            String istante = java.time.Instant.now().toString();
            var audit = snapshot.withArray("auditConfermeIvaSingole");
            var decisione = objectMapper.createObjectNode();
            decisione.put("utente", utenteAudit);
            decisione.put("istante", istante);
            decisione.put("snapshotHash", hash);
            decisione.put("decisione", "APPROVAZIONE_FISCALE_SINGOLA");
            decisione.put("motivo", motivo == null ? "" : motivo.trim());
            audit.add(decisione);
            documento.setDatiEstratti(objectMapper.writeValueAsString(snapshot));
            documenti.save(documento);
            return validaInterna(id, motivo, true, hash, utenteAudit);
        } catch (JsonProcessingException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Snapshot della fattura non leggibile: conferma IVA bloccata.", e);
        }
    }

    private RegistrazioneIvaResponse validaInterna(Long id, String motivo,
            boolean confermaSingola, String hashConferma, String utenteConferma) {
        RegistrazioneIva registrazione = registrazioni.findById(id)
            .orElseThrow(() -> new NotFoundException("Registrazione IVA non trovata: " + id));
        if (registrazione.getStato() != StatoRegistrazioneIva.DA_VERIFICARE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo una bozza da verificare può essere validata.");
        }
        verificaPeriodoNonChiuso(registrazione.getDataRegistrazione());
        if (registrazione.getDocumento() != null) {
            documenti.findByIdForUpdate(registrazione.getDocumento().getId()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "Documento collegato non più disponibile."));
        }
        if (registrazione.getDocumento() != null && registrazione.getDocumento().getDatiEstratti() != null) {
            try {
                JsonNode documentSnapshot = objectMapper.readTree(registrazione.getDocumento().getDatiEstratti());
                boolean hasVatRows = documentSnapshot.path("riepiloghiIva").isArray()
                    || documentSnapshot.path("riepiloghiIvaManuali").isArray();
                boolean aggregateApproved = hasVatRows && approvazioneAggregataIvaService != null
                    && approvazioneAggregataIvaService.documentoApprovato(registrazione.getDocumento());
                boolean singleApproved = confermaSingola && hashConferma != null && utenteConferma != null
                    && confermaSingolaValida(documentSnapshot, hashConferma, utenteConferma);
                if (hasVatRows && !aggregateApproved && !singleApproved) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Registrazione non validabile: serve l'approvazione esplicita della singola fattura oppure, nel flusso separato, l'approvazione aggregata.");
                }
            } catch (JsonProcessingException e) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Snapshot IVA del documento non leggibile: validazione bloccata.", e);
            }
        }
        if ("TD02".equalsIgnoreCase(registrazione.getTipoDocumentoXml())
                || "TD03".equalsIgnoreCase(registrazione.getTipoDocumentoXml())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Acconto/anticipo non validabile in liquidazione finché non è collegato alla fattura finale e riconciliato per evitare doppio conteggio.");
        }
        if (registrazione.getDirezione() == RegistrazioneIva.Direzione.DA_VERIFICARE
                || registrazione.getDataRegistrazione() == null || registrazione.getRighe().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "La registrazione richiede direzione, data e almeno una riga IVA.");
        }
        boolean notaCredito = isNotaCredito(registrazione.getDocumento(), registrazione.getTipoDocumentoXml());
        boolean notaDebito = isNotaDebito(registrazione.getDocumento(), registrazione.getTipoDocumentoXml());
        if (notaCredito && notaDebito) throw new ResponseStatusException(HttpStatus.CONFLICT,
            "Tipologia fiscale ambigua: registrazione non validabile.");
        for (RigaRegistrazioneIva r : registrazione.getRighe()) {
            if (notaCredito && (r.getImponibile() == null || r.getImposta() == null
                    || r.getImponibile().signum() > 0 || r.getImposta().signum() > 0))
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Nota credito: imponibile e imposta devono essere negativi in ogni riga.");
            if (notaDebito && (r.getImponibile() == null || r.getImposta() == null
                    || r.getImponibile().signum() < 0 || r.getImposta().signum() < 0))
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Nota debito: imponibile e imposta devono essere positivi in ogni riga.");
            if (!notaCredito && !notaDebito && r.getImponibile() != null && r.getImposta() != null
                    && (r.getImponibile().signum() < 0 || r.getImposta().signum() < 0))
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Documento ordinario: importi negativi ammessi solo tramite nota credito collegata.");
            if (r.getImponibile() == null || r.getImposta() == null
                    || (r.getAliquotaIva() == null && (r.getNatura() == null || r.getNatura().isBlank()))) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Completare aliquota/natura, imponibile e imposta in tutte le righe prima della validazione.");
            }
            if (r.getTrattamento() == null || r.getTrattamento() == TrattamentoRigaIva.DA_VERIFICARE) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Classificare il trattamento fiscale di ogni riga prima della validazione.");
            }
            if (registrazione.getDirezione() == RegistrazioneIva.Direzione.ACQUISTO
                    && r.getPercentualeDetraibilita() == null) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Indicare la percentuale di detraibilità per ogni riga di acquisto, anche quando è pari a zero.");
            }
            if (r.getPercentualeDetraibilita() != null
                    && (r.getPercentualeDetraibilita().scale() > 2
                        || r.getPercentualeDetraibilita().signum() < 0
                        || r.getPercentualeDetraibilita().compareTo(new BigDecimal("100.00")) > 0)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "La percentuale di detraibilità deve essere compresa tra 0 e 100.");
            }
            if (r.getTrattamento() == TrattamentoRigaIva.ORDINARIO
                    && (r.getAliquotaIva() == null || r.getAliquotaIva().signum() <= 0)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Una riga classificata come ordinaria deve indicare un'aliquota IVA positiva.");
            }
            if (r.getTrattamento() == TrattamentoRigaIva.REGIME_MARGINE
                    && registrazione.getDirezione() == RegistrazioneIva.Direzione.ACQUISTO
                    && r.getPercentualeDetraibilita().signum() != 0) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "L'IVA relativa a un acquisto classificato nel regime del margine non viene detratta in questa registrazione.");
            }
        }
        String prima = serializza(registrazione);
        if (protocolli != null) protocolli.assegna(registrazione);
        registrazione.setStato(StatoRegistrazioneIva.VALIDATA);
        RegistrazioneIva salvata = registrazioni.save(registrazione);
        registraEvento(salvata, EventoRegistrazioneIva.Tipo.VALIDAZIONE, motivo, prima, serializza(salvata));
        return risposta(salvata);
    }

    private boolean confermaSingolaValida(JsonNode snapshot, String hashAtteso, String utente) {
        JsonNode audit = snapshot.path("auditConfermeIvaSingole");
        if (!audit.isArray() || audit.isEmpty()) return false;
        JsonNode ultimo = audit.get(audit.size() - 1);
        return "APPROVAZIONE_FISCALE_SINGOLA".equals(ultimo.path("decisione").asText())
            && utente.equals(ultimo.path("utente").asText())
            && hashAtteso.equals(ultimo.path("snapshotHash").asText())
            && hashAtteso.equals(hashSnapshotConfermaSingola(snapshot));
    }

    private String hashSnapshotConfermaSingola(JsonNode snapshot) {
        try {
            JsonNode copia = snapshot.deepCopy();
            if (copia instanceof com.fasterxml.jackson.databind.node.ObjectNode objectNode) {
                objectNode.remove("auditConfermeIvaSingole");
            }
            byte[] contenuto = objectMapper.writeValueAsBytes(copia);
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(contenuto);
            return java.util.HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("Impossibile calcolare hash dello snapshot di conferma IVA singola.", e);
        }
    }

    @Transactional
    public RegistrazioneIvaResponse riapri(Long id, String motivo) {
        if (motivo == null || motivo.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Il motivo della riapertura IVA è obbligatorio.");
        }
        if (motivo.trim().length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Il motivo della riapertura IVA non può superare 1000 caratteri.");
        }
        RegistrazioneIva registrazione = registrazioni.findById(id)
            .orElseThrow(() -> new NotFoundException("Registrazione IVA non trovata: " + id));
        verificaPeriodoNonChiuso(registrazione.getDataRegistrazione());
        if (registrazione.getStato() != StatoRegistrazioneIva.VALIDATA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "È possibile riaprire solo una registrazione validata e non ancora contabilizzata o stornata.");
        }
        String prima = serializza(registrazione);
        registrazione.setStato(StatoRegistrazioneIva.DA_VERIFICARE);
        RegistrazioneIva salvata = registrazioni.save(registrazione);
        registraEvento(salvata, EventoRegistrazioneIva.Tipo.RIAPERTURA, motivo.trim(), prima, serializza(salvata));
        return risposta(salvata);
    }

    @Transactional
    public RegistrazioneIvaResponse annulla(Long id, String motivo) {
        validaMotivoAzione(motivo);
        RegistrazioneIva registrazione = registrazioni.findByIdForUpdate(id)
            .orElseThrow(() -> new NotFoundException("Registrazione IVA non trovata: " + id));
        if (registrazione.getStato() == StatoRegistrazioneIva.ANNULLATA
                && eventi.findAllByRegistrazioneIdOrderByCreatoIlDesc(id).stream()
                    .anyMatch(e -> e.getTipo() == EventoRegistrazioneIva.Tipo.ANNULLAMENTO
                        && motivo.trim().equals(e.getMotivo()))) return risposta(registrazione);
        if (registrazione.getStato() != StatoRegistrazioneIva.DA_VERIFICARE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Annullamento logico consentito solo per registrazioni DA_VERIFICARE. Per una registrazione VALIDATA usare Storna.");
        }
        verificaBlocchiAzione(registrazione);
        String prima = serializza(registrazione);
        registrazione.setStato(StatoRegistrazioneIva.ANNULLATA);
        RegistrazioneIva salvata = registrazioni.save(registrazione);
        registraEvento(salvata, EventoRegistrazioneIva.Tipo.ANNULLAMENTO, motivo.trim(), prima, serializza(salvata));
        aggiornaSnapshotStatoTerminale(salvata, "ANNULLATA_STAGING", "ANNULLAMENTO", motivo.trim());
        return risposta(salvata);
    }

    @Transactional
    public RegistrazioneIvaResponse storna(Long id, String motivo) {
        validaMotivoAzione(motivo);
        RegistrazioneIva registrazione = registrazioni.findByIdForUpdate(id)
            .orElseThrow(() -> new NotFoundException("Registrazione IVA non trovata: " + id));
        if (registrazione.getStato() == StatoRegistrazioneIva.STORNATA
                && eventi.findAllByRegistrazioneIdOrderByCreatoIlDesc(id).stream()
                    .anyMatch(e -> e.getTipo() == EventoRegistrazioneIva.Tipo.STORNO
                        && motivo.trim().equals(e.getMotivo()))) return risposta(registrazione);
        if (registrazione.getStato() != StatoRegistrazioneIva.VALIDATA
                && registrazione.getStato() != StatoRegistrazioneIva.CONTABILIZZATA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Storno consentito solo per registrazioni VALIDATA o CONTABILIZZATA.");
        }
        if (registrazione.getStato() == StatoRegistrazioneIva.CONTABILIZZATA) {
            var primaNota = primeNote.findFirstByDocumentoIdAndStornoDiIsNullOrderByIdDesc(
                registrazione.getDocumento().getId());
            if (primaNota.isEmpty() || primaNota.get().getStato() != StatoPrimaNota.STORNATA) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Registrazione CONTABILIZZATA: prima stornare la prima nota collegata. Lo storno IVA è consentito solo dopo la scrittura inversa.");
            }
        }
        verificaBlocchiAzione(registrazione);
        String prima = serializza(registrazione);
        registrazione.setStato(StatoRegistrazioneIva.STORNATA);
        RegistrazioneIva salvata = registrazioni.save(registrazione);
        registraEvento(salvata, EventoRegistrazioneIva.Tipo.STORNO, motivo.trim(), prima, serializza(salvata));
        aggiornaSnapshotStatoTerminale(salvata, "STORNATA_STAGING", "STORNO", motivo.trim());
        return risposta(salvata);
    }

    /**
     * Allinea lo stato di revisione nello snapshot documentale quando la registrazione
     * IVA viene annullata/stornata. Lo snapshot e il relativo audit di conferma non
     * vengono rimossi: viene aggiunto un evento append-only dedicato.
     */
    private void aggiornaSnapshotStatoTerminale(RegistrazioneIva registrazione,
            String statoSnapshot, String azione, String motivo) {
        DocumentoAmministrativo documento = registrazione.getDocumento();
        if (documento == null || documento.getDatiEstratti() == null || documento.getDatiEstratti().isBlank()) return;
        try {
            JsonNode parsed = objectMapper.readTree(documento.getDatiEstratti());
            if (!(parsed instanceof ObjectNode root)) return;
            JsonNode revisione = root.path("revisioneIva");
            if (revisione instanceof ObjectNode revisioneObject
                    && revisioneObject.path("stato").asText("").startsWith("CONFERMATA")) {
                revisioneObject.put("stato", statoSnapshot);
                revisioneObject.put("registrazioneIvaId", registrazione.getId());
            }
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            String utente = authentication == null || authentication.getName() == null
                ? "utente-non-identificato" : authentication.getName();
            var audit = root.withArray("auditRegistrazioneIva");
            boolean giaPresente = false;
            for (JsonNode evento : audit) {
                JsonNode eventoId = evento.path("registrazioneIvaId");
                if (eventoId.isNumber() && registrazione.getId().equals(eventoId.longValue())
                        && azione.equals(evento.path("azione").asText())
                        && motivo.equals(evento.path("motivo").asText())) {
                    giaPresente = true;
                    break;
                }
            }
            if (!giaPresente) {
                ObjectNode evento = objectMapper.createObjectNode();
                evento.put("registrazioneIvaId", registrazione.getId());
                evento.put("azione", azione);
                evento.put("statoRegistrazione", registrazione.getStato().name());
                evento.put("utente", utente.length() > 150 ? utente.substring(0, 150) : utente);
                evento.put("data", Instant.now().toString());
                evento.put("motivo", motivo);
                audit.add(evento);
            }
            documento.setDatiEstratti(objectMapper.writeValueAsString(root));
            documenti.save(documento);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Impossibile aggiornare lo snapshot e l'audit IVA del documento.", e);
        }
    }

    private void validaMotivoAzione(String motivo) {
        if (motivo == null || motivo.isBlank() || motivo.trim().length() > 1000)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Il motivo è obbligatorio e deve contenere al massimo 1000 caratteri.");
    }

    private void verificaBlocchiAzione(RegistrazioneIva registrazione) {
        java.time.LocalDate data = registrazione.getDataRegistrazione();
        verificaPeriodoNonChiuso(data);
        Long documentoId = registrazione.getDocumento().getId();
        if (primeNote.existsByDocumentoIdAndStatoIn(documentoId,
                Set.of(StatoPrimaNota.BOZZA, StatoPrimaNota.CONTABILIZZATA))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Operazione bloccata: esiste una prima nota attiva o contabilizzata collegata al documento.");
        }
        if (operazioniMargine.existsByDocumentoIdAndStatoNot(documentoId, StatoOperazioneMargineIva.STORNATA)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Operazione bloccata: esiste un'operazione del margine collegata non ancora stornata.");
        }
        if (data != null && liquidazioniMargine.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
                StatoLiquidazioneMargineGlobale.CONFERMATA, data, data)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Operazione bloccata: la chiusura del margine del periodo è già confermata.");
        }
        if (data != null) {
            java.time.LocalDate inizioPeriodoF24 = java.time.LocalDate.of(data.getYear(),
                ((data.getMonthValue() - 1) / 3) * 3 + 1, 1);
            java.time.LocalDate finePeriodoF24 = inizioPeriodoF24.plusMonths(3).minusDays(1);
            if (movimentiF24.existsByDataPagamentoBetweenAndStatoNot(
                    inizioPeriodoF24, finePeriodoF24, StatoMovimentoF24.ANNULLATO)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Operazione bloccata: il trimestre contiene movimenti F24 attivi; riconciliare o annullare prima i collegamenti.");
            }
        }
    }

    @Transactional(readOnly = true)
    public List<EventoRegistrazioneIvaResponse> eventi(Long id) {
        if (!registrazioni.existsById(id)) throw new NotFoundException("Registrazione IVA non trovata: " + id);
        return eventi.findAllByRegistrazioneIdOrderByCreatoIlDesc(id).stream()
            .map(e -> new EventoRegistrazioneIvaResponse(e.getId(), e.getTipo(), e.getUtente(),
                e.getMotivo(), e.getDatiPrecedenti(), e.getDatiSuccessivi(), e.getCreatoIl()))
            .toList();
    }


    private void verificaPeriodoNonChiuso(java.time.LocalDate data) {
        if (data != null && liquidazioniPeriodiche.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
                StatoLiquidazionePeriodicaIva.CONFERMATA, data, data)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Il periodo IVA è già stato confermato. Le registrazioni storiche non possono essere modificate o riaperte.");
        }
    }

    private void registraEvento(RegistrazioneIva registrazione, EventoRegistrazioneIva.Tipo tipo,
                                String motivo, String prima, String dopo) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String utente = authentication == null || authentication.getName() == null
            ? "utente-non-identificato" : authentication.getName();
        EventoRegistrazioneIva evento = new EventoRegistrazioneIva();
        evento.setRegistrazione(registrazione);
        evento.setTipo(tipo);
        evento.setUtente(utente.length() > 150 ? utente.substring(0, 150) : utente);
        evento.setMotivo(motivo);
        evento.setDatiPrecedenti(prima);
        evento.setDatiSuccessivi(dopo);
        eventi.save(evento);
    }

    private String serializza(RegistrazioneIva registrazione) {
        try {
            var snapshot = new java.util.LinkedHashMap<String, Object>();
            snapshot.put("documentoId", registrazione.getDocumento() == null ? null : registrazione.getDocumento().getId());
            snapshot.put("dataRegistrazione", registrazione.getDataRegistrazione());
            snapshot.put("direzione", registrazione.getDirezione());
            snapshot.put("stato", registrazione.getStato());
            snapshot.put("righe", registrazione.getRighe().stream().map(r -> {
                var m = new java.util.LinkedHashMap<String, Object>();
                m.put("id", r.getId());
                m.put("numeroRiga", r.getNumeroRiga());
                m.put("aliquotaIva", r.getAliquotaIva());
                m.put("natura", r.getNatura());
                m.put("imponibile", r.getImponibile());
                m.put("imposta", r.getImposta());
                m.put("esigibilitaIva", r.getEsigibilitaIva());
                m.put("riferimentoNormativo", r.getRiferimentoNormativo());
                m.put("trattamento", r.getTrattamento());
                m.put("percentualeDetraibilita", r.getPercentualeDetraibilita());
                m.put("datiOriginali", r.getDatiOriginali());
                return m;
            }).toList());
            objectMapper.findAndRegisterModules();
            return objectMapper.writeValueAsString(snapshot);
        } catch (Exception e) {
            throw new IllegalStateException("Impossibile creare lo snapshot di audit della registrazione IVA", e);
        }
    }

    private RegistrazioneIvaResponse creaDaSnapshot(DocumentoAmministrativo documento) {
        if (documento.getDatiEstratti() == null || documento.getDatiEstratti().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il documento non contiene dati strutturati importati. Non è possibile generare la bozza IVA.");
        }

        JsonNode snapshot;
        try {
            snapshot = objectMapper.readTree(documento.getDatiEstratti());
        } catch (JsonProcessingException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "I dati estratti del documento non sono un JSON valido.");
        }

        JsonNode campiDocumento = snapshot.path("campiDocumento");
        JsonNode riepiloghi = snapshot.path("riepiloghiIva");
        if (!riepiloghi.isArray() || riepiloghi.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il documento non contiene righe DatiRiepilogo IVA. Per gli atti PDF la registrazione dovrà essere inserita manualmente.");
        }

        RegistrazioneIva registrazione = new RegistrazioneIva();
        registrazione.setDocumento(documento);
        registrazione.setDataRegistrazione(documento.getDataDocumento());
        registrazione.setValuta(documento.getValuta() == null ? "EUR" : documento.getValuta());
        registrazione.setDirezione(direzione(documento,
            snapshot.path("direzioneConfermata").asText(null),
            campiDocumento.path("direzioneSuggerita").asText(null)));
        registrazione.setTipoDocumentoXml(campiDocumento.path("tipoDocumento").asText(null));
        boolean notaCredito = isNotaCredito(documento, registrazione.getTipoDocumentoXml());
        boolean notaDebito = isNotaDebito(documento, registrazione.getTipoDocumentoXml());
        if (notaCredito && notaDebito) throw new ResponseStatusException(HttpStatus.CONFLICT,
            "Tipologia fiscale ambigua: il documento non può essere contemporaneamente nota credito e nota debito.");
        List<String> avvisi = new ArrayList<>();
        if (registrazione.getDirezione() == RegistrazioneIva.Direzione.DA_VERIFICARE) {
            avvisi.add("Direzione contabile non determinata: verificare se acquisto o vendita.");
        }
        if (registrazione.getTipoDocumentoXml() == null) {
            avvisi.add("Tipo documento FatturaPA non disponibile nello snapshot.");
        }
        JsonNode revisioneConfermata = snapshot.path("revisioneIva");
        JsonNode righeRevisione = revisioneConfermata.path("righe");
        boolean revisioneDisponibile = "CONFERMATA_STAGING".equals(revisioneConfermata.path("stato").asText())
            && righeRevisione.isArray() && righeRevisione.size() == riepiloghi.size();
        int numeroRiga = 0;
        for (JsonNode riepilogo : riepiloghi) {
            numeroRiga++;
            JsonNode decisioneRiga = revisioneDisponibile ? righeRevisione.get(numeroRiga - 1) : com.fasterxml.jackson.databind.node.MissingNode.getInstance();
            if (revisioneDisponibile && decisioneRiga.path("numeroRiga").asInt(-1) != numeroRiga) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Revisione IVA non allineata: numero riga atteso " + numeroRiga + ". Riaprire e salvare la classificazione.");
            }
            RigaRegistrazioneIva riga = new RigaRegistrazioneIva();
            riga.setNumeroRiga(numeroRiga);
            riga.setAliquotaIva(decimal(riepilogo.path("aliquotaIva")));
            riga.setNatura(text(riepilogo.path("natura")));
            riga.setImponibile(decimal(riepilogo.path("imponibile")));
            riga.setImposta(decimal(riepilogo.path("imposta")));
            riga.setImponibile(normalizzaSegnoFiscale(riga.getImponibile(), notaCredito, notaDebito));
            riga.setImposta(normalizzaSegnoFiscale(riga.getImposta(), notaCredito, notaDebito));
            riga.setEsigibilitaIva(text(riepilogo.path("esigibilitaIva")));
            riga.setRiferimentoNormativo(text(riepilogo.path("riferimentoNormativo")));
            String trattamentoConfermato = decisioneRiga.path("trattamento").asText("");
            if (revisioneDisponibile && !trattamentoConfermato.isBlank()) {
                try {
                    riga.setTrattamento(TrattamentoRigaIva.valueOf(trattamentoConfermato));
                    if (decisioneRiga.hasNonNull("percentualeDetraibilita")) {
                        riga.setPercentualeDetraibilita(decimal(decisioneRiga.path("percentualeDetraibilita")));
                    }
                } catch (IllegalArgumentException ex) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Trattamento IVA non riconosciuto alla riga " + numeroRiga + ": " + trattamentoConfermato + ".");
                }
            } else {
                riga.setTrattamento(TrattamentoRigaIva.DA_VERIFICARE);
            }
            try {
                riga.setDatiOriginali(objectMapper.writeValueAsString(riepilogo));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Impossibile conservare il riepilogo IVA originale", e);
            }
            registrazione.aggiungiRiga(riga);
            if (riga.getAliquotaIva() == null && (riga.getNatura() == null || riga.getNatura().isBlank())) {
                avvisi.add("Riga riepilogo " + numeroRiga + ": aliquota e natura non sono valorizzate.");
            }
        }
        registrazione.setAvvisi(avvisi.isEmpty() ? null : String.join("\n", avvisi));
        registrazione.setStato(StatoRegistrazioneIva.DA_VERIFICARE);
        RegistrazioneIva salvata = registrazioni.save(registrazione);
        registraEvento(salvata, EventoRegistrazioneIva.Tipo.CREAZIONE_BOZZA,
            "Bozza generata dai dati strutturati della fattura importata.", null, serializza(salvata));
        return risposta(salvata);
    }

    private RegistrazioneIva.Direzione direzione(DocumentoAmministrativo documento,
                                                   String direzioneConfermata,
                                                   String direzioneSuggerita) {
        if ("ACQUISTO".equalsIgnoreCase(direzioneConfermata)) return RegistrazioneIva.Direzione.ACQUISTO;
        if ("VENDITA".equalsIgnoreCase(direzioneConfermata)) return RegistrazioneIva.Direzione.VENDITA;
        if ("ACQUISTO".equalsIgnoreCase(direzioneSuggerita)) return RegistrazioneIva.Direzione.ACQUISTO;
        if ("VENDITA".equalsIgnoreCase(direzioneSuggerita)) return RegistrazioneIva.Direzione.VENDITA;
        return switch (documento.getTipo()) {
            case FATTURA_ACQUISTO, ATTO_ACQUISTO -> RegistrazioneIva.Direzione.ACQUISTO;
            case FATTURA_VENDITA, ATTO_VENDITA -> RegistrazioneIva.Direzione.VENDITA;
            default -> RegistrazioneIva.Direzione.DA_VERIFICARE;
        };
    }

    private BigDecimal decimal(JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull() || value.asText().isBlank()) return null;
        try {
            return new BigDecimal(value.asText().trim());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Valore numerico non valido nel riepilogo IVA: " + value.asText());
        }
    }

    private String text(JsonNode value) {
        return value == null || value.isMissingNode() || value.isNull() || value.asText().isBlank()
            ? null : value.asText().trim();
    }

    private boolean isNotaCredito(DocumentoAmministrativo documento, String tipoXml) {
        return documento != null && documento.getTipo() == DocumentoAmministrativo.Tipo.NOTA_CREDITO
            || tipoXml != null && Set.of("TD04", "TD08").contains(tipoXml.trim().toUpperCase(java.util.Locale.ROOT));
    }

    private boolean isNotaDebito(DocumentoAmministrativo documento, String tipoXml) {
        return documento != null && documento.getTipo() == DocumentoAmministrativo.Tipo.NOTA_DEBITO
            || tipoXml != null && Set.of("TD05", "TD09").contains(tipoXml.trim().toUpperCase(java.util.Locale.ROOT));
    }

    private BigDecimal normalizzaSegnoFiscale(BigDecimal value, boolean notaCredito, boolean notaDebito) {
        if (value == null) return null;
        if (notaCredito) return value.abs().negate();
        if (notaDebito) return value.abs();
        return value;
    }

    private RegistrazioneIvaResponse risposta(RegistrazioneIva e) {
        DocumentoAmministrativo d = e.getDocumento();
        List<RigaRegistrazioneIvaResponse> righe = e.getRighe().stream()
            .map(r -> new RigaRegistrazioneIvaResponse(r.getId(), r.getNumeroRiga(),
                r.getAliquotaIva(), r.getNatura(), r.getImponibile(), r.getImposta(),
                r.getEsigibilitaIva(), r.getRiferimentoNormativo(), r.getDatiOriginali(),
                r.getTrattamento(), r.getPercentualeDetraibilita()))
            .toList();
        return new RegistrazioneIvaResponse(e.getId(), d.getId(), d.getNumeroDocumento(),
            d.getDataDocumento(), e.getDirezione(), e.getDataRegistrazione(), e.getDataRicezione(), e.getDataCompetenzaDetrazione(), e.getRegistroProtocollo(),
            e.getAnnoProtocollo(), e.getNumeroProtocollo(), e.getTipoDocumentoXml(),
            e.getValuta(), e.getStato(), e.getAvvisi(), righe, e.getCreatoIl(), e.getModificatoIl());
    }
}
