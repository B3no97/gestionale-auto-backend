package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.AnagraficaAmministrativaRepository;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.dto.*;
import com.example.gestionale_auto.contabilita.model.*;
import com.example.gestionale_auto.contabilita.repository.ContoContabileRepository;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.contabilita.repository.PeriodoContabileRepository;
import com.example.gestionale_auto.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ContabilitaService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final ContoContabileRepository conti;
    private final PrimaNotaRepository primaNota;
    private final DocumentoAmministrativoRepository documenti;
    private final AnagraficaAmministrativaRepository anagrafiche;
    private final PeriodoContabileRepository periodi;

    @Transactional(readOnly = true)
    public List<ContoContabileResponse> conti() {
        return conti.findAllByOrderByCodiceAsc().stream().map(this::risposta).toList();
    }

    @Transactional
    public ContoContabileResponse creaConto(ContoContabileRequest request) {
        String codice = request.codice().trim();
        if (conti.findByCodiceIgnoreCase(codice).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Esiste già un conto con questo codice.");
        }
        ContoContabile padre = null;
        if (request.contoPadreId() != null) {
            padre = conti.findById(request.contoPadreId())
                .orElseThrow(() -> new NotFoundException("Conto padre non trovato: " + request.contoPadreId()));
            if (padre.isMovimentabile() || padre.getClasse() != request.classe()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Il conto padre deve essere un conto di gruppo della stessa classe.");
            }
        }
        ContoContabile conto = new ContoContabile();
        conto.setCodice(codice);
        conto.setDescrizione(request.descrizione().trim());
        conto.setClasse(request.classe());
        conto.setContoPadre(padre);
        conto.setMovimentabile(request.movimentabile() == null || request.movimentabile());
        TipoPartitarioConto tipoPartitario = request.tipoPartitario() == null
            ? TipoPartitarioConto.NESSUNO : request.tipoPartitario();
        verificaConfigurazionePartitario(tipoPartitario, conto.isMovimentabile(), padre);
        conto.setTipoPartitario(tipoPartitario);
        conto.setAttivo(request.attivo() == null || request.attivo());
        if (padre != null && conto.isMovimentabile() && !padre.isAttivo()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Non è possibile creare un conto movimentabile sotto un conto padre disattivato.");
        }
        return risposta(conti.save(conto));
    }

    @Transactional
    public ContoContabileResponse aggiornaConto(Long id, ContoContabileRequest request) {
        ContoContabile conto = conti.findById(id)
            .orElseThrow(() -> new NotFoundException("Conto contabile non trovato: " + id));
        String codice = request.codice().trim();
        String descrizione = request.descrizione().trim();
        conti.findByCodiceIgnoreCase(codice)
            .filter(esistente -> !esistente.getId().equals(id))
            .ifPresent(esistente -> { throw new ResponseStatusException(HttpStatus.CONFLICT, "Esiste già un conto con questo codice."); });

        boolean movimentabile = request.movimentabile() == null ? conto.isMovimentabile() : request.movimentabile();
        TipoPartitarioConto tipoPartitario = request.tipoPartitario() == null
            ? conto.getTipoPartitario() : request.tipoPartitario();
        boolean utilizzato = primaNota.existsByRighe_Conto_Id(id);
        if (utilizzato) {
            Long contoPadreCorrenteId = conto.getContoPadre() == null ? null : conto.getContoPadre().getId();
            boolean modificaIdentitaContabile = !conto.getCodice().equals(codice)
                || !conto.getDescrizione().equals(descrizione)
                || conto.getClasse() != request.classe()
                || !Objects.equals(contoPadreCorrenteId, request.contoPadreId())
                || conto.isMovimentabile() != movimentabile
                || conto.getTipoPartitario() != tipoPartitario;
            if (modificaIdentitaContabile) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Il conto è già utilizzato in prima nota: codice, descrizione, classe, gerarchia, movimentabilità e tipo di partitario non possono essere modificati. È possibile modificarne lo stato attivo.");
            }
        }

        if (movimentabile && conti.existsByContoPadreId(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Un conto che contiene sottoconti non può essere movimentabile.");
        }
        ContoContabile padre = null;
        if (request.contoPadreId() != null) {
            if (request.contoPadreId().equals(id)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Un conto non può essere padre di sé stesso.");
            }
            padre = conti.findById(request.contoPadreId())
                .orElseThrow(() -> new NotFoundException("Conto padre non trovato: " + request.contoPadreId()));
            if (padre.isMovimentabile() || !padre.isAttivo() || padre.getClasse() != request.classe()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Il conto padre deve essere un conto di gruppo attivo della stessa classe.");
            }
            ContoContabile antenato = padre;
            while (antenato != null) {
                if (antenato.getId().equals(id)) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "La gerarchia dei conti non può contenere cicli.");
                }
                antenato = antenato.getContoPadre();
            }
        }
        conto.setCodice(codice);
        conto.setDescrizione(descrizione);
        conto.setClasse(request.classe());
        conto.setContoPadre(padre);
        conto.setMovimentabile(movimentabile);
        verificaConfigurazionePartitario(tipoPartitario, movimentabile, padre);
        conto.setTipoPartitario(tipoPartitario);
        conto.setAttivo(request.attivo() == null ? conto.isAttivo() : request.attivo());
        return risposta(conti.save(conto));
    }

    @Transactional(readOnly = true)
    public List<PrimaNotaResponse> elencoPrimaNota() {
        return primaNota.findAllByOrderByDataRegistrazioneDescIdDesc().stream().map(this::risposta).toList();
    }

    @Transactional(readOnly = true)
    public PrimaNotaResponse dettaglioPrimaNota(Long id) {
        return primaNota.findWithDetailsById(id).map(this::risposta)
            .orElseThrow(() -> new NotFoundException("Registrazione di prima nota non trovata: " + id));
    }

    @Transactional
    public PrimaNotaResponse creaBozza(PrimaNotaRequest request) {
        if (request.chiaveIdempotenza() != null && !request.chiaveIdempotenza().isBlank()) {
            var esistente = primaNota.findByChiaveIdempotenza(request.chiaveIdempotenza().trim());
            if (esistente.isPresent()) {
                return risposta(primaNota.findWithDetailsById(esistente.get().getId()).orElse(esistente.get()));
            }
        }
        PrimaNota entry = new PrimaNota();
        applica(entry, request);
        entry.setStato(StatoPrimaNota.BOZZA);
        entry.setUtenteCreazione(utenteCorrente());
        return risposta(primaNota.save(entry));
    }

    @Transactional
    public PrimaNotaResponse aggiornaBozza(Long id, PrimaNotaRequest request) {
        PrimaNota entry = primaNota.findWithDetailsById(id)
            .orElseThrow(() -> new NotFoundException("Registrazione di prima nota non trovata: " + id));
        if (entry.getStato() != StatoPrimaNota.BOZZA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo una bozza può essere modificata.");
        }
        if (request.chiaveIdempotenza() != null && !request.chiaveIdempotenza().isBlank()) {
            primaNota.findByChiaveIdempotenza(request.chiaveIdempotenza().trim())
                .filter(e -> !e.getId().equals(id))
                .ifPresent(e -> { throw new ResponseStatusException(HttpStatus.CONFLICT, "Chiave di idempotenza già utilizzata."); });
        }
        applica(entry, request);
        return risposta(primaNota.save(entry));
    }

    @Transactional
    public PrimaNotaResponse contabilizza(Long id) {
        PrimaNota entry = primaNota.findWithDetailsByIdForUpdate(id)
            .orElseThrow(() -> new NotFoundException("Registrazione di prima nota non trovata: " + id));
        if (entry.getStato() != StatoPrimaNota.BOZZA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo una bozza può essere contabilizzata.");
        }
        BigDecimal dare = totale(entry, true);
        BigDecimal avere = totale(entry, false);
        if (dare.compareTo(ZERO) <= 0 || dare.compareTo(avere) != 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "La prima nota non è quadrata: il totale Dare deve essere positivo e coincidere con il totale Avere.");
        }
        if (entry.getRighe().size() < 2) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Una scrittura contabile richiede almeno due righe.");
        }
        PeriodoContabile periodo = periodi.findFirstByDataInizioLessThanEqualAndDataFineGreaterThanEqual(
                entry.getDataRegistrazione(), entry.getDataRegistrazione())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Non esiste un periodo contabile aperto che includa la data della scrittura."));
        if (periodo.getStato() != StatoPeriodoContabile.APERTO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La data della scrittura ricade in un periodo contabile chiuso.");
        }
        for (RigaPrimaNota riga : entry.getRighe()) {
            verificaAnagraficaPerConto(riga.getConto(), riga.getAnagrafica());
            if (!riga.getConto().isAttivo() || !riga.getConto().isMovimentabile()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Tutte le righe devono utilizzare conti attivi e movimentabili.");
            }
        }
        entry.setStato(StatoPrimaNota.CONTABILIZZATA);
        entry.setContabilizzataIl(Instant.now());
        entry.setUtenteContabilizzazione(utenteCorrente());
        return risposta(primaNota.save(entry));
    }

    @Transactional
    public PrimaNotaResponse annullaBozza(Long id, String motivo) {
        PrimaNota entry = primaNota.findWithDetailsByIdForUpdate(id)
            .orElseThrow(() -> new NotFoundException("Registrazione di prima nota non trovata: " + id));
        if (entry.getStato() != StatoPrimaNota.BOZZA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "È possibile annullare esclusivamente una bozza non contabilizzata.");
        }
        if (motivo == null || motivo.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Indicare il motivo dell'annullamento della bozza.");
        }
        entry.setStato(StatoPrimaNota.ANNULLATA);
        entry.setMotivoAnnullamento(motivo.trim());
        entry.setUtenteAnnullamento(utenteCorrente());
        entry.setAnnullataIl(Instant.now());
        return risposta(primaNota.save(entry));
    }

    @Transactional
    public PrimaNotaResponse storna(Long id, StornoPrimaNotaRequest request) {
        PrimaNota originale = primaNota.findWithDetailsByIdForUpdate(id)
            .orElseThrow(() -> new NotFoundException("Registrazione di prima nota non trovata: " + id));
        if (originale.getStato() != StatoPrimaNota.CONTABILIZZATA
                && originale.getStato() != StatoPrimaNota.STORNATA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "È possibile stornare esclusivamente una registrazione contabilizzata.");
        }
        if (originale.getStorno() != null) {
            return risposta(originale.getStorno());
        }
        if (originale.getStato() == StatoPrimaNota.STORNATA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "La registrazione risulta stornata ma non è collegata alla relativa scrittura inversa. Richiede una verifica manuale.");
        }
        if (request.dataRegistrazione() == null || request.motivo() == null || request.motivo().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Indicare la data della scrittura di storno e il relativo motivo.");
        }
        if (request.dataRegistrazione().isBefore(originale.getDataRegistrazione())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "La data dello storno non può precedere la data della registrazione originaria.");
        }

        PeriodoContabile periodo = periodi.findFirstByDataInizioLessThanEqualAndDataFineGreaterThanEqual(
                request.dataRegistrazione(), request.dataRegistrazione())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Non esiste un periodo contabile che includa la data dello storno."));
        if (periodo.getStato() != StatoPeriodoContabile.APERTO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "La data dello storno ricade in un periodo contabile chiuso.");
        }

        BigDecimal totaleDare = totale(originale, true);
        BigDecimal totaleAvere = totale(originale, false);
        if (originale.getRighe().size() < 2 || totaleDare.compareTo(ZERO) <= 0
                || totaleDare.compareTo(totaleAvere) != 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "La registrazione originaria non risulta quadrata: lo storno automatico non può essere generato.");
        }

        Instant adesso = Instant.now();
        String motivo = request.motivo().trim();
        PrimaNota storno = new PrimaNota();
        storno.setDataRegistrazione(request.dataRegistrazione());
        storno.setDescrizione(("Storno della scrittura #" + id + " - " + motivo).substring(
            0, Math.min(500, ("Storno della scrittura #" + id + " - " + motivo).length())));
        storno.setDocumento(originale.getDocumento());
        storno.setOrigine(OriginePrimaNota.RETTIFICA);
        storno.setRiferimentoOrigine("Storno di prima nota #" + id);
        storno.setChiaveIdempotenza("STORNO:" + id);
        storno.setStornoDi(originale);
        storno.setMotivoStorno(motivo);
        storno.setStato(StatoPrimaNota.CONTABILIZZATA);
        storno.setUtenteCreazione(utenteCorrente());
        storno.setUtenteContabilizzazione(utenteCorrente());
        storno.setContabilizzataIl(adesso);

        for (RigaPrimaNota rigaOriginale : originale.getRighe()) {
            RigaPrimaNota rigaStorno = new RigaPrimaNota();
            rigaStorno.setNumeroRiga(rigaOriginale.getNumeroRiga());
            rigaStorno.setConto(rigaOriginale.getConto());
            rigaStorno.setContoCodiceSnapshot(rigaOriginale.getContoCodiceSnapshot());
            rigaStorno.setContoDescrizioneSnapshot(rigaOriginale.getContoDescrizioneSnapshot());
            rigaStorno.setAnagrafica(rigaOriginale.getAnagrafica());
            rigaStorno.setDescrizione("Storno: " + (rigaOriginale.getDescrizione() == null
                ? originale.getDescrizione() : rigaOriginale.getDescrizione()));
            rigaStorno.setDare(nvl(rigaOriginale.getAvere()));
            rigaStorno.setAvere(nvl(rigaOriginale.getDare()));
            storno.aggiungiRiga(rigaStorno);
        }

        PrimaNota salvata = primaNota.save(storno);
        originale.setStorno(salvata);
        originale.setStato(StatoPrimaNota.STORNATA);
        return risposta(salvata);
    }

    private void applica(PrimaNota entry, PrimaNotaRequest request) {
        entry.setDataRegistrazione(request.dataRegistrazione());
        entry.setDescrizione(request.descrizione().trim());
        entry.setOrigine(request.origine());
        entry.setRiferimentoOrigine(request.riferimentoOrigine());
        entry.setChiaveIdempotenza(request.chiaveIdempotenza() == null || request.chiaveIdempotenza().isBlank() ? null : request.chiaveIdempotenza().trim());
        if (request.documentoId() == null) {
            entry.setDocumento(null);
        } else {
            DocumentoAmministrativo documento = documenti.findById(request.documentoId())
                .orElseThrow(() -> new NotFoundException("Documento amministrativo non trovato: " + request.documentoId()));
            if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Documento archiviato: ripristinarlo prima di collegarlo a una nuova prima nota.");
            }
            entry.setDocumento(documento);
        }

        Set<Integer> numeri = new HashSet<>();
        List<RigaPrimaNota> righe = request.righe().stream().map(r -> {
            if (r.numeroRiga() <= 0 || !numeri.add(r.numeroRiga())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Numerazione delle righe non valida o duplicata.");
            }
            BigDecimal dare = r.dare() == null ? ZERO : r.dare();
            BigDecimal avere = r.avere() == null ? ZERO : r.avere();
            if (dare.signum() < 0 || avere.signum() < 0 || (dare.signum() > 0 && avere.signum() > 0)
                    || (dare.signum() == 0 && avere.signum() == 0)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Ogni riga deve avere un importo positivo solo in Dare oppure solo in Avere.");
            }
            if (dare.scale() > 2 || avere.scale() > 2) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Gli importi devono avere al massimo due decimali.");
            }
            ContoContabile conto = conti.findById(r.contoId())
                .orElseThrow(() -> new NotFoundException("Conto contabile non trovato: " + r.contoId()));
            if (!conto.isAttivo() || !conto.isMovimentabile()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Il conto selezionato non è attivo o non è movimentabile.");
            }
            AnagraficaAmministrativa anagrafica = r.anagraficaId() == null ? null
                : anagrafiche.findById(r.anagraficaId())
                    .orElseThrow(() -> new NotFoundException("Anagrafica amministrativa non trovata: " + r.anagraficaId()));
            verificaAnagraficaPerConto(conto, anagrafica);
            RigaPrimaNota riga = new RigaPrimaNota();
            riga.setNumeroRiga(r.numeroRiga());
            riga.setConto(conto);
            riga.setAnagrafica(anagrafica);
            riga.setContoCodiceSnapshot(conto.getCodice());
            riga.setContoDescrizioneSnapshot(conto.getDescrizione());
            riga.setDescrizione(r.descrizione());
            riga.setDare(dare);
            riga.setAvere(avere);
            riga.setPrimaNota(entry);
            return riga;
        }).toList();
        entry.sostituisciRighe(righe);
    }

    private void verificaConfigurazionePartitario(TipoPartitarioConto tipo, boolean movimentabile,
                                                   ContoContabile contoPadre) {
        if (tipo != null && tipo != TipoPartitarioConto.NESSUNO
                && (!movimentabile || contoPadre != null)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Solo un conto movimentabile di dettaglio può essere configurato come conto clienti o fornitori.");
        }
    }

    private void verificaAnagraficaPerConto(ContoContabile conto, AnagraficaAmministrativa anagrafica) {
        TipoPartitarioConto tipo = conto.getTipoPartitario();
        if (tipo == TipoPartitarioConto.NESSUNO) {
            if (anagrafica != null) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Il conto selezionato non è configurato per il partitario clienti o fornitori.");
            }
            return;
        }
        if (anagrafica == null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                tipo == TipoPartitarioConto.CLIENTE
                    ? "Il conto è configurato per il partitario clienti: selezionare un cliente."
                    : "Il conto è configurato per il partitario fornitori: selezionare un fornitore.");
        }
        AnagraficaAmministrativa.Ruolo ruolo = anagrafica.getRuolo();
        boolean compatibile = tipo == TipoPartitarioConto.CLIENTE
            ? ruolo == AnagraficaAmministrativa.Ruolo.CLIENTE || ruolo == AnagraficaAmministrativa.Ruolo.ENTRAMBI
            : ruolo == AnagraficaAmministrativa.Ruolo.FORNITORE || ruolo == AnagraficaAmministrativa.Ruolo.ENTRAMBI;
        if (!compatibile) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                tipo == TipoPartitarioConto.CLIENTE
                    ? "Il conto è configurato per il partitario clienti: selezionare un cliente."
                    : "Il conto è configurato per il partitario fornitori: selezionare un fornitore.");
        }
    }

    private BigDecimal totale(PrimaNota entry, boolean dare) {
        return entry.getRighe().stream()
            .map(r -> dare ? r.getDare() : r.getAvere())
            .filter(v -> v != null)
            .reduce(ZERO, BigDecimal::add);
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    private String utenteCorrente() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String nome = authentication == null ? null : authentication.getName();
        return nome == null || nome.isBlank() ? "utente-non-identificato" : nome.substring(0, Math.min(nome.length(), 150));
    }

    private ContoContabileResponse risposta(ContoContabile conto) {
        return new ContoContabileResponse(conto.getId(), conto.getCodice(), conto.getDescrizione(),
            conto.getClasse(), conto.getContoPadre() == null ? null : conto.getContoPadre().getId(),
            conto.getContoPadre() == null ? null : conto.getContoPadre().getCodice(),
            conto.isMovimentabile(), conto.isAttivo(), conto.getTipoPartitario());
    }

    private PrimaNotaResponse risposta(PrimaNota entry) {
        List<RigaPrimaNotaResponse> righe = entry.getRighe().stream()
            .map(r -> {
                AnagraficaAmministrativa anagrafica = r.getAnagrafica();
                return new RigaPrimaNotaResponse(r.getId(), r.getNumeroRiga(), r.getConto().getId(),
                    r.getContoCodiceSnapshot(), r.getContoDescrizioneSnapshot(), r.getDescrizione(),
                    r.getDare(), r.getAvere(), anagrafica == null ? null : anagrafica.getId(),
                    anagrafica == null ? null : anagrafica.getDenominazione());
            })
            .toList();
        BigDecimal dare = totale(entry, true);
        BigDecimal avere = totale(entry, false);
        DocumentoAmministrativo documento = entry.getDocumento();
        PrimaNota stornoDi = entry.getStornoDi();
        PrimaNota storno = entry.getStorno();
        return new PrimaNotaResponse(entry.getId(), entry.getDataRegistrazione(), entry.getDescrizione(),
            documento == null ? null : documento.getId(), documento == null ? null : documento.getNumeroDocumento(),
            entry.getOrigine(), entry.getRiferimentoOrigine(), entry.getStato(), dare, avere, dare.subtract(avere),
            entry.getUtenteCreazione(), entry.getUtenteContabilizzazione(), entry.getContabilizzataIl(),
            stornoDi == null ? null : stornoDi.getId(), storno == null ? null : storno.getId(),
            entry.getMotivoStorno(), entry.getMotivoAnnullamento(), entry.getUtenteAnnullamento(),
            entry.getAnnullataIl(), righe);
    }
}
