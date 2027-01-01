package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.iva.dto.CreaMovimentoF24Request;
import com.example.gestionale_auto.iva.dto.MovimentoF24Response;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.LiquidazionePeriodicaIvaRepository;
import com.example.gestionale_auto.iva.repository.MovimentoF24Repository;
import com.example.gestionale_auto.iva.repository.PropostaF24IvaRepository;
import com.example.gestionale_auto.iva.repository.LiquidazioneRettificaIvaRepository;
import com.example.gestionale_auto.iva.repository.ConfigurazioneIvaRepository;
import com.example.gestionale_auto.iva.dto.PropostaF24IvaResponse;
import com.example.gestionale_auto.iva.dto.DifferimentoIvaResponse;
import lombok.RequiredArgsConstructor;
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
public class MovimentoF24Service {
    private final MovimentoF24Repository movimenti;
    private final LiquidazionePeriodicaIvaRepository liquidazioni;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PropostaF24IvaRepository proposte;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private LiquidazioneRettificaIvaRepository rettifiche;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ConfigurazioneIvaRepository configurazioni;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private GestioneF24AnnualeService gestioneF24AnnualeService;


    /**
     * Produces an immutable F24 proposal, not a payment or a submitted F24.
     * Only quarterly Q1-Q3 cases with an amount above EUR 100 are deterministic here.
     */
    @Transactional
    public PropostaF24IvaResponse generaPropostaDaLiquidazione(Long liquidazioneId) {
        if (proposte == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
            "Archivio proposte F24 non disponibile.");
        LiquidazionePeriodicaIva liquidazione = liquidazioni.findById(liquidazioneId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Liquidazione IVA non trovata."));
        if (liquidazione.getStato() != StatoLiquidazionePeriodicaIva.CONFERMATA)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La proposta F24 richiede una liquidazione confermata.");
        if (liquidazione.getPeriodicita() != PeriodicitaIva.TRIMESTRALE)
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Generazione automatica disponibile solo per periodicità trimestrale; mensile da configurare.");
        int quarter = (liquidazione.getDal().getMonthValue() - 1) / 3 + 1;
        if (quarter < 1 || quarter > 4)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Periodo trimestrale non riconosciuto.");

        if (configurazioni == null)
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Configurazione IVA confermata non disponibile: proposta F24 automatica bloccata.");
        ConfigurazioneIva configurazione = configurazioni.findById(1L)
            .filter(c -> c.getStato() == StatoConfigurazioneIva.CONFERMATA
                && c.getPeriodicita() == PeriodicitaIva.TRIMESTRALE)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                "Configurazione IVA trimestrale non confermata: proposta F24 automatica bloccata."));
        RegimeVersamentoTrimestrale regimeVersamento = configurazione.getRegimeVersamentoTrimestrale();
        if (regimeVersamento == null)
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Regime di versamento trimestrale non configurato: proposta F24 automatica bloccata.");
        if (quarter == 4 && regimeVersamento != RegimeVersamentoTrimestrale.SPECIALE_ART74_COMMA4)
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Q4 per i trimestrali per opzione confluisce nel saldo annuale 6099: serve riconciliazione annuale confermata.");
        if (quarter == 4 && regimeVersamento == RegimeVersamentoTrimestrale.SPECIALE_ART74_COMMA4) {
            // Il Q4 dei trimestrali speciali ex art. 74 ha il proprio codice 6034.
        }

        BigDecimal base = liquidazione.getImportoDaVersare();
        BigDecimal acconto6035Applicato = BigDecimal.ZERO.setScale(2);
        String hash = sha256(liquidazione.getDatiSnapshot());
        String codice = switch (quarter) {
            case 1 -> "6031";
            case 2 -> "6032";
            case 3 -> "6033";
            case 4 -> "6034";
            default -> throw new IllegalStateException("Codice tributo trimestrale non mappato.");
        };
        if (!movimenti.findAllByCodiceTributoAndAnnoRiferimentoAndStato(
                codice, liquidazione.getAl().getYear(), StatoMovimentoF24.DA_VERIFICARE).isEmpty())
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Esistono movimenti F24 " + codice + " non validati: proposta bloccata fino alla riconciliazione.");
        if (rettifiche != null) {
            var latest = rettifiche.findTopByLiquidazioneIdOrderByVersioneDesc(liquidazioneId);
            if (latest.isPresent()) {
                base = latest.get().getImportoDaVersare();
                hash = latest.get().getHashSnapshot();
            }
        }
        if (quarter == 4 && regimeVersamento == RegimeVersamentoTrimestrale.SPECIALE_ART74_COMMA4) {
            if (!movimenti.findAllByCodiceTributoAndAnnoRiferimentoAndStato(
                    "6035", liquidazione.getAl().getYear(), StatoMovimentoF24.DA_VERIFICARE).isEmpty())
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Esistono movimenti 6035 non validati: riconciliare prima la proposta 6034.");
            if (gestioneF24AnnualeService == null)
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ledger annuale non disponibile: scomputo 6035 dal Q4 bloccato.");
            BigDecimal accontoVersato = gestioneF24AnnualeService
                .verificaAcconto6035Completo(liquidazione.getAl().getYear());
            acconto6035Applicato = accontoVersato.setScale(2, java.math.RoundingMode.HALF_UP);
            if (accontoVersato.compareTo(base) > 0)
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Acconto 6035 superiore al debito Q4: riconciliazione manuale richiesta.");
            if (acconto6035Applicato.signum() > 0) {
                base = base.subtract(acconto6035Applicato);
                hash = sha256(hash + "|6035|" + acconto6035Applicato.toPlainString());
            }
            if (base.signum() <= 0)
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Acconto 6035 già versato: il Q4 è interamente coperto, nessun F24 6034 da generare.");
        }

        if (quarter < 4 && regimeVersamento == RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542
                && gestioneF24AnnualeService != null) {
            DifferimentoIvaResponse ledger = gestioneF24AnnualeService.registraDifferimento(liquidazioneId);
            if (ledger == null)
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ledger differimento non ha restituito una risposta verificabile: proposta F24 bloccata.");
            if ("DIFFERITO".equals(ledger.stato()))
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Importo differito nel ledger persistente fino al trimestre successivo; nessun F24 da generare ora.");
            if (!"DA_VERSARE".equals(ledger.stato()))
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ledger differimento in stato " + ledger.stato() + ": proposta F24 automatica non disponibile.");
            base = ledger.importoDaVersare();
            hash = ledger.hashSnapshot();
        }

        if (base == null || base.signum() <= 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "La liquidazione non presenta un importo a debito positivo da proporre in F24.");
        if (quarter < 4 && regimeVersamento == RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542
                && gestioneF24AnnualeService == null
                && base.compareTo(new BigDecimal("100.00")) <= 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Ledger differimento non disponibile: importo pari o inferiore a 100 euro sospeso.");

        String key = "IVA-LIQ-" + liquidazioneId + "-" + hash;
        var existing = proposte.findByChiaveIdempotenza(key);
        if (existing.isPresent()) return rispostaProposta(existing.get());

        // L'1% è dovuto solo ai trimestrali per opzione ex art. 7; non ai trimestrali speciali art. 74.
        BigDecimal interessi = quarter < 4
                && regimeVersamento == RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542
            ? base.multiply(new BigDecimal("0.01")).setScale(2, java.math.RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(2, java.math.RoundingMode.HALF_UP);
        PropostaF24Iva proposta = new PropostaF24Iva();
        proposta.setLiquidazione(liquidazione);
        proposta.setChiaveIdempotenza(key);
        proposta.setCodiceTributo(codice);
        proposta.setAnnoRiferimento(liquidazione.getAl().getYear());
        proposta.setImpostaBase(base.setScale(2, java.math.RoundingMode.HALF_UP));
        proposta.setInteressi(interessi);
        proposta.setImportoTotale(base.add(interessi).setScale(2, java.math.RoundingMode.HALF_UP));
        proposta.setHashLiquidazione(hash);
        proposta.setAcconto6035Applicato(acconto6035Applicato);
        proposta.setScadenza(ScadenzeF24.prossimoGiornoLavorativo(quarter == 4
            ? LocalDate.of(liquidazione.getAl().getYear() + 1, 2, 16)
            : LocalDate.of(liquidazione.getAl().getYear(), quarter * 3 + 2, 16)));
        try {
            return rispostaProposta(proposte.saveAndFlush(proposta));
        } catch (org.springframework.dao.DataIntegrityViolationException duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Concorrenza sulla proposta F24 trimestrale: esiste già una proposta per la stessa liquidazione.");
        }
    }

    private String sha256(String value) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest((value == null ? "" : value).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 non disponibile.", e);
        }
    }

    private PropostaF24IvaResponse rispostaProposta(PropostaF24Iva e) {
        return new PropostaF24IvaResponse(e.getId(), e.getLiquidazione().getId(), e.getCodiceTributo(),
            e.getAnnoRiferimento(), e.getImpostaBase(), e.getInteressi(), e.getImportoTotale(),
            e.getHashLiquidazione(), e.getCreataIl(), e.getScadenza(), e.getAcconto6035Applicato());
    }

    @Transactional(readOnly = true)
    public List<MovimentoF24Response> elenco() {
        return movimenti.findAllByOrderByDataPagamentoDescIdDesc().stream().map(this::risposta).toList();
    }

    @Transactional
    public MovimentoF24Response crea(CreaMovimentoF24Request request) {
        verificaImporti(request.importoDebito(), request.importoCredito());
        MovimentoF24 movimento = new MovimentoF24();
        movimento.setDataPagamento(request.dataPagamento());
        movimento.setProtocollo(normalizza(request.protocollo()));
        movimento.setCodiceTributo(request.codiceTributo().trim().toUpperCase());
        movimento.setAnnoRiferimento(request.annoRiferimento());
        movimento.setImportoDebito(request.importoDebito());
        movimento.setImportoCredito(request.importoCredito());
        movimento.setNote(normalizza(request.note()));
        movimento.setCreatoDa(utenteCorrente());
        if (request.liquidazioneId() != null) {
            LiquidazionePeriodicaIva liquidazione = liquidazioni.findById(request.liquidazioneId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Liquidazione IVA collegata non trovata."));
            if (liquidazione.getStato() != StatoLiquidazionePeriodicaIva.CONFERMATA) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Un movimento F24 può essere riconciliato solo con una liquidazione IVA confermata.");
            }
            movimento.setLiquidazione(liquidazione);
        }
        movimento.setStato(StatoMovimentoF24.DA_VERIFICARE);
        return risposta(movimenti.save(movimento));
    }

    @Transactional
    public MovimentoF24Response valida(Long id) {
        MovimentoF24 movimento = trova(id);
        if (movimento.getStato() != StatoMovimentoF24.DA_VERIFICARE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Solo un movimento F24 da verificare può essere validato.");
        }
        movimento.setStato(StatoMovimentoF24.VALIDATO);
        movimento.setValidatoDa(utenteCorrente());
        movimento.setValidatoIl(Instant.now());
        return risposta(movimenti.save(movimento));
    }

    @Transactional
    public MovimentoF24Response annulla(Long id, String motivo) {
        MovimentoF24 movimento = trova(id);
        if (movimento.getStato() == StatoMovimentoF24.ANNULLATO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Il movimento F24 è già annullato.");
        }
        if (motivo == null || motivo.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Indicare il motivo dell'annullamento.");
        }
        movimento.setStato(StatoMovimentoF24.ANNULLATO);
        movimento.setAnnullatoDa(utenteCorrente());
        movimento.setAnnullatoIl(Instant.now());
        movimento.setMotivoAnnullamento(motivo.length() > 1000 ? motivo.substring(0, 1000) : motivo);
        return risposta(movimenti.save(movimento));
    }

    @Transactional(readOnly = true)
    public List<MovimentoF24Response> perLiquidazione(Long liquidazioneId) {
        if (!liquidazioni.existsById(liquidazioneId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Liquidazione IVA non trovata.");
        }
        return movimenti.findAllByLiquidazioneIdAndStatoOrderByDataPagamentoAscIdAsc(
            liquidazioneId, StatoMovimentoF24.VALIDATO).stream().map(this::risposta).toList();
    }

    private MovimentoF24 trova(Long id) {
        return movimenti.findById(id).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Movimento F24 non trovato."));
    }

    private void verificaImporti(BigDecimal debito, BigDecimal credito) {
        if (debito == null || credito == null || debito.signum() < 0 || credito.signum() < 0
                || debito.scale() > 2 || credito.scale() > 2
                || (debito.signum() == 0 && credito.signum() == 0)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Indicare un importo a debito o a credito, non negativo e con massimo due decimali.");
        }
    }

    private String normalizza(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String utenteCorrente() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String nome = authentication == null ? null : authentication.getName();
        return nome == null || nome.isBlank() ? "utente-non-identificato"
            : nome.substring(0, Math.min(nome.length(), 150));
    }

    private MovimentoF24Response risposta(MovimentoF24 e) {
        LiquidazionePeriodicaIva l = e.getLiquidazione();
        BigDecimal saldo = e.getImportoDebito().subtract(e.getImportoCredito());
        return new MovimentoF24Response(e.getId(), e.getDataPagamento(), e.getProtocollo(),
            e.getCodiceTributo(), e.getAnnoRiferimento(), e.getImportoDebito(), e.getImportoCredito(),
            saldo, l == null ? null : l.getId(), l == null ? null : l.getDal(), l == null ? null : l.getAl(),
            e.getStato(), e.getNote(), e.getCreatoDa(), e.getCreatoIl(), e.getValidatoDa(), e.getValidatoIl(),
            e.getAnnullatoDa(), e.getAnnullatoIl(), e.getMotivoAnnullamento());
    }
}
