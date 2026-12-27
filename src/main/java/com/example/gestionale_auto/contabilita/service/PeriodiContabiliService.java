package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.contabilita.dto.*;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import com.example.gestionale_auto.contabilita.model.*;
import com.example.gestionale_auto.contabilita.repository.*;
import com.example.gestionale_auto.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PeriodiContabiliService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final PeriodoContabileRepository periodi;
    private final EventoPeriodoContabileRepository eventi;
    private final PrimaNotaRepository primaNota;
    private final RigaPrimaNotaRepository righe;
    private final ContoContabileRepository conti;
    private final DocumentoAmministrativoRepository documenti;
    private final RegistrazioneIvaRepository registrazioniIva;

    @Transactional(readOnly = true)
    public List<PeriodoContabileResponse> periodi() {
        return periodi.findAllByOrderByDataInizioDesc().stream().map(this::risposta).toList();
    }

    @Transactional
    public PeriodoContabileResponse crea(PeriodoContabileRequest request) {
        if (request.dataInizio().isAfter(request.dataFine()) || request.anno() != request.dataInizio().getYear()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Indicare un intervallo valido e un esercizio coerente con l'anno di inizio.");
        }
        if (periodi.findByAnno(request.anno()).isPresent()
                || periodi.existsByDataInizioLessThanEqualAndDataFineGreaterThanEqual(request.dataFine(), request.dataInizio())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Esiste già un periodo contabile sovrapposto o con lo stesso anno.");
        }
        PeriodoContabile periodo = new PeriodoContabile();
        periodo.setAnno(request.anno());
        periodo.setDataInizio(request.dataInizio());
        periodo.setDataFine(request.dataFine());
        periodo.setStato(StatoPeriodoContabile.APERTO);
        PeriodoContabile salvato = periodi.save(periodo);
        registraEvento(salvato, EventoPeriodoContabile.Tipo.CREAZIONE, "Apertura periodo contabile.");
        return risposta(salvato);
    }

    @Transactional
    public PeriodoContabileResponse chiudi(Long id, String motivo) {
        PeriodoContabile periodo = periodi.findById(id)
            .orElseThrow(() -> new NotFoundException("Periodo contabile non trovato: " + id));
        if (periodo.getStato() != StatoPeriodoContabile.APERTO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Il periodo contabile risulta già chiuso.");
        }
        long bozze = primaNota.countByDataRegistrazioneBetweenAndStato(
            periodo.getDataInizio(), periodo.getDataFine(), StatoPrimaNota.BOZZA);
        if (bozze > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Non è possibile chiudere il periodo: sono presenti " + bozze + " bozze di prima nota da completare o annullare.");
        }
        long contabilizzate = primaNota.countByDataRegistrazioneBetweenAndStato(
            periodo.getDataInizio(), periodo.getDataFine(), StatoPrimaNota.CONTABILIZZATA);
        if (contabilizzate == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Chiusura bloccata: nessuna scrittura contabilizzata nel periodo. La chiusura non può essere usata per certificare un periodo vuoto.");
        }
        List<DocumentoAmministrativo> documentiPeriodo = documenti.findAllByDataDocumentoBetweenAndStatoNotOrderByDataDocumentoAscIdAsc(
            periodo.getDataInizio(), periodo.getDataFine(), DocumentoAmministrativo.Stato.ARCHIVIATO);
        List<String> blocchiDocumenti = new java.util.ArrayList<>();
        for (DocumentoAmministrativo documento : documentiPeriodo) {
            boolean documentoFiscale = switch (documento.getTipo()) {
                case FATTURA_ACQUISTO, FATTURA_VENDITA, NOTA_CREDITO, NOTA_DEBITO -> true;
                default -> false;
            };
            if (!documentoFiscale) continue;
            RegistrazioneIva registrazione = registrazioniIva.findByDocumentoId(documento.getId()).orElse(null);
            if (registrazione == null || !java.util.Set.of(StatoRegistrazioneIva.VALIDATA, StatoRegistrazioneIva.CONTABILIZZATA)
                    .contains(registrazione.getStato())) {
                blocchiDocumenti.add("Documento #" + documento.getId() + ": registrazione IVA assente o non validata.");
                continue;
            }
            List<com.example.gestionale_auto.contabilita.model.PrimaNota> scrittureDocumento =
                primaNota.findAllByDocumentoId(documento.getId());
            boolean primaNotaContabilizzata = scrittureDocumento.stream()
                .anyMatch(n -> n.getStato() == StatoPrimaNota.CONTABILIZZATA);
            if (!primaNotaContabilizzata)
                blocchiDocumenti.add("Documento #" + documento.getId() + ": prima nota non contabilizzata.");
            if (documento.getAnagrafica() == null
                    || (documento.getTipo() == DocumentoAmministrativo.Tipo.FATTURA_VENDITA
                        && !java.util.Set.of(com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa.Ruolo.CLIENTE,
                            com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa.Ruolo.ENTRAMBI)
                            .contains(documento.getAnagrafica().getRuolo()))) {
                blocchiDocumenti.add("Documento #" + documento.getId() + ": controparte cliente assente o con ruolo non compatibile.");
            } else {
                boolean partitaControparte = scrittureDocumento.stream()
                    .filter(n -> n.getStato() == StatoPrimaNota.CONTABILIZZATA)
                    .flatMap(n -> n.getRighe().stream())
                    .anyMatch(r -> r.getAnagrafica() != null
                        && documento.getAnagrafica().getId().equals(r.getAnagrafica().getId())
                        && r.getConto() != null
                        && ((documento.getTipo() == DocumentoAmministrativo.Tipo.FATTURA_VENDITA
                                && r.getConto().getTipoPartitario() == com.example.gestionale_auto.contabilita.model.TipoPartitarioConto.CLIENTE)
                            || (documento.getTipo() == DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
                                && r.getConto().getTipoPartitario() == com.example.gestionale_auto.contabilita.model.TipoPartitarioConto.FORNITORE)
                            || (documento.getTipo() != DocumentoAmministrativo.Tipo.FATTURA_VENDITA
                                && documento.getTipo() != DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
                                && r.getConto().getTipoPartitario() != com.example.gestionale_auto.contabilita.model.TipoPartitarioConto.NESSUNO)));
                if (!partitaControparte)
                    blocchiDocumenti.add("Documento #" + documento.getId() + ": partita cliente/fornitore non raccordata alla prima nota.");
            }
        }
        if (!blocchiDocumenti.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Chiusura bloccata: la catena documento → IVA → contabilità non è completa. "
                    + String.join(" ", blocchiDocumenti.subList(0, Math.min(10, blocchiDocumenti.size()))));
        }
        periodo.setStato(StatoPeriodoContabile.CHIUSO);
        periodo.setChiusoIl(java.time.Instant.now());
        periodo.setChiusoDa(utenteCorrente());
        PeriodoContabile salvato = periodi.save(periodo);
        registraEvento(salvato, EventoPeriodoContabile.Tipo.CHIUSURA, motivo);
        return risposta(salvato);
    }

    @Transactional
    public PeriodoContabileResponse riapri(Long id, String motivo) {
        PeriodoContabile periodo = periodi.findById(id)
            .orElseThrow(() -> new NotFoundException("Periodo contabile non trovato: " + id));
        if (periodo.getStato() != StatoPeriodoContabile.CHIUSO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "È possibile riaprire solo un periodo chiuso.");
        }
        periodo.setStato(StatoPeriodoContabile.APERTO);
        periodo.setChiusoIl(null);
        periodo.setChiusoDa(null);
        PeriodoContabile salvato = periodi.save(periodo);
        registraEvento(salvato, EventoPeriodoContabile.Tipo.RIAPERTURA, motivo);
        return risposta(salvato);
    }

    @Transactional(readOnly = true)
    public List<EventoPeriodoContabileResponse> eventi(Long id) {
        if (!periodi.existsById(id)) throw new NotFoundException("Periodo contabile non trovato: " + id);
        return eventi.findAllByPeriodoIdOrderByCreatoIlDesc(id).stream()
            .map(e -> new EventoPeriodoContabileResponse(e.getId(), e.getTipo(), e.getUtente(), e.getMotivo(), e.getCreatoIl()))
            .toList();
    }

    @Transactional(readOnly = true)
    public List<BilancioVerificaRigaResponse> bilancioVerifica(LocalDate dal, LocalDate al) {
        validaIntervallo(dal, al);
        return righe.bilancioVerifica(dal, al);
    }

    @Transactional(readOnly = true)
    public List<BilancioVerificaCompletoRigaResponse> bilancioVerificaCompleto(LocalDate dal, LocalDate al) {
        validaIntervallo(dal, al);
        return righe.bilancioVerificaCompleto(dal, al).stream()
            .map(riga -> {
                BigDecimal aperturaDare = nvl(riga.getAperturaDare());
                BigDecimal aperturaAvere = nvl(riga.getAperturaAvere());
                BigDecimal movimentiDare = nvl(riga.getMovimentiDare());
                BigDecimal movimentiAvere = nvl(riga.getMovimentiAvere());
                BigDecimal saldoFinale = aperturaDare.subtract(aperturaAvere)
                    .add(movimentiDare).subtract(movimentiAvere);
                return new BilancioVerificaCompletoRigaResponse(
                    riga.getContoId(), riga.getCodice(), riga.getDescrizione(), riga.getClasse(),
                    aperturaDare.subtract(aperturaAvere).max(ZERO),
                    aperturaAvere.subtract(aperturaDare).max(ZERO),
                    movimentiDare, movimentiAvere,
                    saldoFinale.max(ZERO), saldoFinale.negate().max(ZERO));
            })
            .toList();
    }

    @Transactional(readOnly = true)
    public List<MastroContabileRigaResponse> mastro(Long contoId, LocalDate dal, LocalDate al) {
        validaIntervallo(dal, al);
        if (!conti.existsById(contoId)) throw new NotFoundException("Conto contabile non trovato: " + contoId);
        BigDecimal saldo = nvl(righe.saldoAperturaConto(contoId, dal));
        List<MastroContabileRigaResponse> risultato = new java.util.ArrayList<>();
        if (saldo.compareTo(BigDecimal.ZERO) != 0) {
            BigDecimal dareApertura = saldo.signum() > 0 ? saldo : ZERO;
            BigDecimal avereApertura = saldo.signum() < 0 ? saldo.abs() : ZERO;
            risultato.add(new MastroContabileRigaResponse(dal.minusDays(1), null,
                "Saldo iniziale al " + dal, null, null, 0, dareApertura, avereApertura, saldo));
        }
        for (RigaPrimaNota riga : righe.findMovimentiConto(contoId, dal, al)) {
            saldo = saldo.add(nvl(riga.getDare())).subtract(nvl(riga.getAvere()));
            var entry = riga.getPrimaNota();
            var documento = entry.getDocumento();
            risultato.add(new MastroContabileRigaResponse(entry.getDataRegistrazione(), entry.getId(),
                entry.getDescrizione(), documento == null ? null : documento.getId(),
                documento == null ? null : documento.getNumeroDocumento(), riga.getNumeroRiga(),
                riga.getDare(), riga.getAvere(), saldo));
        }
        return risultato;
    }

    private void validaIntervallo(LocalDate dal, LocalDate al) {
        if (dal == null || al == null || dal.isAfter(al)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Intervallo date non valido.");
        }
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    private void registraEvento(PeriodoContabile periodo, EventoPeriodoContabile.Tipo tipo, String motivo) {
        EventoPeriodoContabile evento = new EventoPeriodoContabile();
        evento.setPeriodo(periodo);
        evento.setTipo(tipo);
        evento.setUtente(utenteCorrente());
        evento.setMotivo(motivo);
        eventi.save(evento);
    }

    private String utenteCorrente() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String nome = authentication == null ? null : authentication.getName();
        return nome == null || nome.isBlank() ? "utente-non-identificato" : nome.substring(0, Math.min(nome.length(), 150));
    }

    private PeriodoContabileResponse risposta(PeriodoContabile p) {
        return new PeriodoContabileResponse(p.getId(), p.getAnno(), p.getDataInizio(), p.getDataFine(),
            p.getStato(), p.getChiusoIl(), p.getChiusoDa());
    }
}
