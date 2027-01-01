package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.dto.CreaLiquidazionePeriodicaIvaRequest;
import com.example.gestionale_auto.iva.dto.LiquidazionePeriodicaIvaProspettoResponse;
import com.example.gestionale_auto.iva.dto.LiquidazionePeriodicaIvaSalvataResponse;
import com.example.gestionale_auto.iva.dto.RegistroIvaRiepilogoResponse;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class LiquidazionePeriodicaIvaService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    @org.springframework.beans.factory.annotation.Autowired
    private ApprovazioneAggregataIvaService approvazioneAggregataIvaService;

    private final DocumentoAmministrativoRepository documenti;
    private final LiquidazionePeriodicaIvaRepository liquidazioni;
    private final LiquidazioneMargineGlobaleRepository liquidazioniMargine;
    private final RegistrazioneIvaRepository registrazioni;
    private final OperazioneMargineIvaRepository operazioniMargine;
    private final ConfigurazioneIvaRepository configurazioni;
    private final RegistroIvaService registroIvaService;
    private final ObjectMapper objectMapper;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private LiquidazioneRettificaIvaRepository rettifiche;

    @Transactional(readOnly = true)
    public List<LiquidazionePeriodicaIvaSalvataResponse> elenco() {
        return liquidazioni.findAllByOrderByDalDesc().stream().map(this::risposta).toList();
    }

    @Transactional
    public LiquidazionePeriodicaIvaSalvataResponse creaBozza(CreaLiquidazionePeriodicaIvaRequest request) {
        verificaConfigurazione(request.dal(), request.al());
        verificaAnteprimaAggregataApprovata(request.dal(), request.al());
        if (liquidazioni.existsByStatoNotAndDalLessThanEqualAndAlGreaterThanEqual(
                StatoLiquidazionePeriodicaIva.ANNULLATA, request.al(), request.dal())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Esiste già una liquidazione IVA, anche in bozza, sovrapposta al periodo richiesto.");
        }
        BigDecimal credito = determinaCreditoPrecedente(request.dal(), request.creditoPrecedente());
        verificaRegistrazioniIncomplete(request.dal(), request.al());
        LiquidazionePeriodicaIvaProspettoResponse prospetto = calcolaPeriodo(request.dal(), request.al(), credito);

        LiquidazionePeriodicaIva entity = new LiquidazionePeriodicaIva();
        entity.setDal(prospetto.dal());
        entity.setAl(prospetto.al());
        entity.setPeriodicita(PeriodicitaIva.valueOf(prospetto.periodicita()));
        entity.setStato(StatoLiquidazionePeriodicaIva.BOZZA);
        entity.setCreditoPrecedente(credito);
        applicaRisultato(entity, prospetto);
        entity.setCreataDa(utenteCorrente());
        return risposta(liquidazioni.save(entity));
    }

    @Transactional
    public LiquidazionePeriodicaIvaSalvataResponse conferma(Long id) {
        LiquidazionePeriodicaIva entity = liquidazioni.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Bozza di liquidazione IVA non trovata."));
        if (entity.getStato() != StatoLiquidazionePeriodicaIva.BOZZA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo una bozza può essere confermata.");
        }
        verificaConfigurazione(entity.getDal(), entity.getAl());
        verificaAnteprimaAggregataApprovata(entity.getDal(), entity.getAl());
        verificaSequenzaPrecedente(entity.getDal(), entity.getCreditoPrecedente());
        verificaRegistrazioniIncomplete(entity.getDal(), entity.getAl());
        LiquidazionePeriodicaIvaProspettoResponse prospetto =
            calcolaPeriodo(entity.getDal(), entity.getAl(), entity.getCreditoPrecedente());
        applicaRisultato(entity, prospetto);
        entity.setStato(StatoLiquidazionePeriodicaIva.CONFERMATA);
        entity.setConfermataDa(utenteCorrente());
        entity.setConfermataIl(Instant.now());
        return risposta(liquidazioni.save(entity));
    }

    @Transactional
    public LiquidazionePeriodicaIvaSalvataResponse annulla(Long id, String motivo) {
        LiquidazionePeriodicaIva entity = liquidazioni.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Bozza di liquidazione IVA non trovata."));
        if (entity.getStato() != StatoLiquidazionePeriodicaIva.BOZZA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "È possibile annullare solo una bozza non confermata.");
        }
        if (motivo == null || motivo.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Indicare il motivo dell'annullamento.");
        }
        entity.setStato(StatoLiquidazionePeriodicaIva.ANNULLATA);
        entity.setAnnullataDa(utenteCorrente());
        entity.setAnnullataIl(Instant.now());
        entity.setMotivoAnnullamento(motivo.length() > 1000 ? motivo.substring(0, 1000) : motivo);
        return risposta(liquidazioni.save(entity));
    }

    @Transactional
    public List<com.example.gestionale_auto.iva.dto.LiquidazioneRettificaIvaResponse> rettifica(Long id, String motivo) {
        if (rettifiche == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
            "Registro versioni rettifiche non disponibile.");
        if (motivo == null || motivo.isBlank() || motivo.trim().length() > 1000)
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il motivo della rettifica è obbligatorio (massimo 1000 caratteri).");
        LiquidazionePeriodicaIva iniziale = liquidazioni.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Liquidazione IVA non trovata."));
        if (iniziale.getStato() != StatoLiquidazionePeriodicaIva.CONFERMATA)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "È rettificabile solo una liquidazione confermata.");

        List<LiquidazionePeriodicaIva> periodi = liquidazioni
            .findAllByDalGreaterThanEqualOrderByDalAsc(iniziale.getDal()).stream()
            .filter(x -> x.getStato() == StatoLiquidazionePeriodicaIva.CONFERMATA)
            .toList();
        if (periodi.isEmpty() || !periodi.get(0).getId().equals(id))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Sequenza delle liquidazioni confermate non coerente.");

        BigDecimal credito = iniziale.getCreditoPrecedente();
        var liquidazionePrecedente = liquidazioni.findTopByStatoNotAndAlBeforeOrderByAlDesc(
            StatoLiquidazionePeriodicaIva.ANNULLATA, iniziale.getDal());
        if (liquidazionePrecedente.isPresent()) {
            LiquidazionePeriodicaIva precedente = liquidazionePrecedente.get();
            if (precedente.getStato() != StatoLiquidazionePeriodicaIva.CONFERMATA
                    || !precedente.getAl().plusDays(1).equals(iniziale.getDal())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Rettifica bloccata: la liquidazione precedente non è confermata o la sequenza dei periodi non è continua.");
            }
            credito = creditoEffettivo(precedente);
        }
        LocalDate finePrecedente = null;
        List<com.example.gestionale_auto.iva.dto.LiquidazioneRettificaIvaResponse> result = new java.util.ArrayList<>();
        for (LiquidazionePeriodicaIva candidato : periodi) {
            LiquidazionePeriodicaIva periodo = liquidazioni.findByIdForUpdate(candidato.getId())
                .filter(p -> p.getStato() == StatoLiquidazionePeriodicaIva.CONFERMATA)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                    "Liquidazione modificata durante la rettifica: ripetere la verifica."));
            if (finePrecedente != null && !finePrecedente.plusDays(1).equals(periodo.getDal()))
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Rettifica a cascata bloccata: esiste un salto nella sequenza dei periodi confermati.");
            verificaConfigurazione(periodo.getDal(), periodo.getAl());
            verificaAnteprimaAggregataApprovata(periodo.getDal(), periodo.getAl());
            verificaRegistrazioniIncomplete(periodo.getDal(), periodo.getAl());
            LiquidazionePeriodicaIvaProspettoResponse prospetto =
                calcolaPeriodo(periodo.getDal(), periodo.getAl(), credito);
            String snapshot;
            try {
                objectMapper.findAndRegisterModules();
                snapshot = objectMapper.writeValueAsString(prospetto);
            } catch (Exception e) {
                throw new IllegalStateException("Impossibile creare lo snapshot immutabile della rettifica.", e);
            }
            LiquidazioneRettificaIva versione = new LiquidazioneRettificaIva();
            versione.setLiquidazione(periodo);
            versione.setVersione((int) rettifiche.countByLiquidazioneId(periodo.getId()) + 1);
            versione.setPeriodoDal(periodo.getDal());
            versione.setPeriodoAl(periodo.getAl());
            versione.setCreditoPrecedente(credito);
            versione.setSaldo(prospetto.saldo());
            versione.setImportoDaVersare(prospetto.importoDaVersare());
            versione.setCreditoDaRiportare(prospetto.creditoDaRiportare());
            versione.setDatiSnapshot(snapshot);
            versione.setHashSnapshot(sha256(snapshot));
            versione.setMotivo(periodo.getId().equals(id) ? motivo.trim()
                : "Ricalcolo a cascata dalla rettifica della liquidazione " + id + ": " + motivo.trim());
            versione.setCreataDa(utenteCorrente());
            versione = rettifiche.save(versione);
            result.add(new com.example.gestionale_auto.iva.dto.LiquidazioneRettificaIvaResponse(
                versione.getId(), periodo.getId(), versione.getVersione(), periodo.getDal(), periodo.getAl(),
                versione.getCreditoPrecedente(), versione.getSaldo(), versione.getImportoDaVersare(),
                versione.getCreditoDaRiportare(), versione.getHashSnapshot(), versione.getMotivo(),
                versione.getCreataDa(), versione.getCreataIl(), versione.getDatiSnapshot()));
            credito = prospetto.creditoDaRiportare();
            finePrecedente = periodo.getAl();
        }
        return result;
    }

    private String sha256(String value) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 non disponibile.", e);
        }
    }

    private BigDecimal creditoEffettivo(LiquidazionePeriodicaIva periodo) {
        if (rettifiche == null) return periodo.getCreditoDaRiportare();
        return rettifiche.findTopByLiquidazioneIdOrderByVersioneDesc(periodo.getId())
            .map(LiquidazioneRettificaIva::getCreditoDaRiportare)
            .orElse(periodo.getCreditoDaRiportare());
    }

    private void verificaAnteprimaAggregataApprovata(LocalDate dal, LocalDate al) {
        Page<DocumentoAmministrativo> pagina = documenti
            .findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
                dal, al, PageRequest.of(0, 5));
        while (pagina != null && pagina.hasContent()) {
            for (DocumentoAmministrativo documento : pagina.getContent()) {
                DocumentoAmministrativo locked = documenti.findByIdForUpdate(documento.getId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "Documento rimosso durante il preflight della liquidazione."));
                if (locked.getDatiEstratti() == null) continue;
                try {
                    JsonNode snapshot = objectMapper.readTree(locked.getDatiEstratti());
                    boolean hasVatRows = snapshot.path("riepiloghiIva").isArray()
                        || snapshot.path("riepiloghiIvaManuali").isArray();
                    if (hasVatRows && !approvazioneAggregataIvaService.documentoApprovato(locked)) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Liquidazione bloccata: esiste un documento IVA del periodo non incluso in un'anteprima aggregata esplicitamente approvata da Simone.");
                    }
                } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Snapshot IVA non leggibile: liquidazione bloccata.", e);
                }
            }
            if (!pagina.hasNext()) break;
            pagina = documenti.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
                dal, al, pagina.nextPageable());
        }
        for (RegistrazioneIva registrazione : registrazioni.findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(dal, al)) {
            if (registrazione.getStato() == StatoRegistrazioneIva.ANNULLATA
                    || registrazione.getStato() == StatoRegistrazioneIva.STORNATA) continue;
            if (registrazione.getDocumento() == null || registrazione.getDocumento().getDatiEstratti() == null) continue;
            try {
                JsonNode snapshot = objectMapper.readTree(registrazione.getDocumento().getDatiEstratti());
                boolean hasVatRows = snapshot.path("riepiloghiIva").isArray()
                    || snapshot.path("riepiloghiIvaManuali").isArray();
                if (hasVatRows && (registrazione.getDocumento() == null
                        || !approvazioneAggregataIvaService.documentoApprovato(registrazione.getDocumento()))) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Liquidazione bloccata: prima dell'alimentazione persistente serve l'approvazione esplicita dell'anteprima IVA trimestrale aggregata di Simone.");
                }
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Snapshot IVA non leggibile: liquidazione bloccata.", e);
            }
        }
    }

    private LiquidazionePeriodicaIvaProspettoResponse calcolaPeriodo(
            LocalDate dal, LocalDate al, BigDecimal creditoPrecedente) {
        RegistroIvaRiepilogoResponse registro = registroIvaService.registro(dal, al);
        BigDecimal ivaMargine = impostaMargineConfermata(dal, al);
        BigDecimal ivaVenditeTotali = registro.impostaVenditeOrdinarie().add(ivaMargine);
        BigDecimal saldo = ivaVenditeTotali.subtract(registro.impostaDetraibile()).subtract(creditoPrecedente);
        BigDecimal daVersare = saldo.signum() > 0 ? saldo : ZERO;
        BigDecimal creditoDaRiportare = saldo.signum() < 0 ? saldo.abs() : ZERO;
        ConfigurazioneIva configurazione = configurazioni.findById(1L).orElseThrow();
        return new LiquidazionePeriodicaIvaProspettoResponse(dal, al, configurazione.getPeriodicita().name(),
            registro.impostaVenditeOrdinarie(), ivaMargine, ivaVenditeTotali, registro.impostaDetraibile(),
            creditoPrecedente, saldo, daVersare, creditoDaRiportare, registro.righe(),
            "Prospetto gestionale non ufficiale. Non comprende ancora tutte le rettifiche, il reverse charge, lo split payment, i crediti/compensazioni particolari, i versamenti F24 e le operazioni non imponibili/esportazioni. Verificare le registrazioni e gli adempimenti prima dell'utilizzo fiscale.");
    }

    private BigDecimal impostaMargineConfermata(LocalDate dal, LocalDate al) {
        List<OperazioneMargineIva> operazioniPeriodo =
            operazioniMargine.findAllByDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(dal, al);
        boolean daVerificare = operazioniPeriodo.stream()
            .anyMatch(o -> o.getStato() == StatoOperazioneMargineIva.DA_VERIFICARE);
        if (daVerificare) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Esistono operazioni del margine da verificare nel periodo.");
        }
        boolean presenti = operazioniPeriodo.stream()
            .anyMatch(o -> o.getStato() == StatoOperazioneMargineIva.VALIDATA);
        var chiusura = liquidazioniMargine.findByDalAndAl(dal, al);
        if (!presenti && (chiusura.isEmpty()
                || chiusura.get().getStato() == StatoLiquidazioneMargineGlobale.ANNULLATA)) return ZERO;
        if (chiusura.isEmpty() || chiusura.get().getStato() != StatoLiquidazioneMargineGlobale.CONFERMATA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Le operazioni del margine devono essere chiuse e confermate prima della liquidazione IVA complessiva.");
        }
        try {
            JsonNode snapshot = objectMapper.readTree(chiusura.get().getDatiSnapshot());
            JsonNode imposta = snapshot.get("ivaMargineTotale");
            if (imposta == null || imposta.isNull()) {
                if (!presenti) return ZERO;
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La chiusura del margine non contiene il calcolo IVA per aliquota. Verificare la chiusura prima di procedere.");
            }
            return imposta.decimalValue();
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Impossibile leggere lo snapshot IVA della chiusura del margine.", e);
        }
    }

    private void verificaRegistrazioniIncomplete(LocalDate dal, LocalDate al) {
        boolean incomplete = registrazioni.findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(dal, al)
            .stream().anyMatch(r -> r.getStato() != StatoRegistrazioneIva.ANNULLATA
                && r.getStato() != StatoRegistrazioneIva.STORNATA
                && (r.getStato() == StatoRegistrazioneIva.DA_VERIFICARE
                    || r.getDirezione() == RegistrazioneIva.Direzione.DA_VERIFICARE));
        if (incomplete) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Nel periodo ci sono registrazioni IVA o direzioni ancora da verificare.");
        }
    }

    private BigDecimal determinaCreditoPrecedente(LocalDate dal, BigDecimal richiesto) {
        var precedente = liquidazioni.findTopByStatoNotAndAlBeforeOrderByAlDesc(
            StatoLiquidazionePeriodicaIva.ANNULLATA, dal);
        if (precedente.isPresent()) {
            LiquidazionePeriodicaIva p = precedente.get();
            if (p.getStato() != StatoLiquidazionePeriodicaIva.CONFERMATA
                    || !p.getAl().plusDays(1).equals(dal)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La liquidazione IVA precedente deve essere confermata e non devono esserci salti di periodo.");
            }
            if (richiesto != null && richiesto.compareTo(p.getCreditoDaRiportare()) != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Il credito iniziale è determinato automaticamente dalla liquidazione precedente.");
            }
            return p.getCreditoDaRiportare();
        }
        if (richiesto == null || richiesto.signum() < 0 || richiesto.scale() > 2) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Per la prima liquidazione inserire il credito IVA iniziale riconciliato, anche pari a zero.");
        }
        return richiesto;
    }

    private void verificaSequenzaPrecedente(LocalDate dal, BigDecimal creditoAtteso) {
        var precedente = liquidazioni.findTopByStatoNotAndAlBeforeOrderByAlDesc(
            StatoLiquidazionePeriodicaIva.ANNULLATA, dal);
        if (precedente.isPresent()) {
            LiquidazionePeriodicaIva p = precedente.get();
            if (p.getStato() != StatoLiquidazionePeriodicaIva.CONFERMATA
                    || !p.getAl().plusDays(1).equals(dal)
                    || p.getCreditoDaRiportare().compareTo(creditoAtteso) != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La liquidazione IVA precedente non è confermata o il credito riportato non coincide.");
            }
        }
    }

    private void verificaConfigurazione(LocalDate dal, LocalDate al) {
        if (dal == null || al == null || dal.isAfter(al)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Intervallo del periodo non valido.");
        }
        ConfigurazioneIva configurazione = configurazioni.findById(1L)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                "Configurare prima il regime e la periodicità IVA."));
        if (configurazione.getStato() != StatoConfigurazioneIva.CONFERMATA
                || configurazione.getPeriodicita() == PeriodicitaIva.DA_VERIFICARE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Confermare la configurazione IVA e la periodicità prima di liquidare.");
        }
        LocalDate inizio = configurazione.getPeriodicita() == PeriodicitaIva.MENSILE
            ? dal.withDayOfMonth(1)
            : LocalDate.of(dal.getYear(), ((dal.getMonthValue() - 1) / 3) * 3 + 1, 1);
        LocalDate fine = configurazione.getPeriodicita() == PeriodicitaIva.MENSILE
            ? inizio.plusMonths(1).minusDays(1) : inizio.plusMonths(3).minusDays(1);
        if (!dal.equals(inizio) || !al.equals(fine)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                configurazione.getPeriodicita() == PeriodicitaIva.MENSILE
                    ? "Indicare un mese solare completo." : "Indicare un trimestre solare completo.");
        }
    }

    private void applicaRisultato(LiquidazionePeriodicaIva entity, LiquidazionePeriodicaIvaProspettoResponse prospetto) {
        entity.setSaldo(prospetto.saldo());
        entity.setImportoDaVersare(prospetto.importoDaVersare());
        entity.setCreditoDaRiportare(prospetto.creditoDaRiportare());
        try {
            objectMapper.findAndRegisterModules();
            entity.setDatiSnapshot(objectMapper.writeValueAsString(prospetto));
        } catch (Exception e) {
            throw new IllegalStateException("Impossibile salvare lo snapshot della liquidazione IVA.", e);
        }
    }

    private LiquidazionePeriodicaIvaSalvataResponse risposta(LiquidazionePeriodicaIva entity) {
        try {
            objectMapper.findAndRegisterModules();
            LiquidazionePeriodicaIvaProspettoResponse prospetto =
                objectMapper.readValue(entity.getDatiSnapshot(), LiquidazionePeriodicaIvaProspettoResponse.class);
            return new LiquidazionePeriodicaIvaSalvataResponse(entity.getId(), entity.getStato(), prospetto,
                entity.getCreataDa(), entity.getCreataIl(), entity.getConfermataDa(), entity.getConfermataIl(),
                entity.getAnnullataDa(), entity.getAnnullataIl(), entity.getMotivoAnnullamento());
        } catch (Exception e) {
            throw new IllegalStateException("Impossibile leggere lo snapshot della liquidazione IVA.", e);
        }
    }

    private String utenteCorrente() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String nome = authentication == null ? null : authentication.getName();
        return nome == null || nome.isBlank() ? "utente-non-identificato"
            : nome.substring(0, Math.min(nome.length(), 150));
    }
}
