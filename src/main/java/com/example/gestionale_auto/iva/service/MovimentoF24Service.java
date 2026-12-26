package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.iva.dto.CreaMovimentoF24Request;
import com.example.gestionale_auto.iva.dto.MovimentoF24Response;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.LiquidazionePeriodicaIvaRepository;
import com.example.gestionale_auto.iva.repository.MovimentoF24Repository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MovimentoF24Service {
    private final MovimentoF24Repository movimenti;
    private final LiquidazionePeriodicaIvaRepository liquidazioni;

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

    @Transactional
    public MovimentoF24Response annullaSoloTest(Long id, String motivo) {
        MovimentoF24 movimento = trova(id);
        boolean testLabel = (movimento.getNote() != null && movimento.getNote().trim().toUpperCase().startsWith("TEST-"))
            || (movimento.getProtocollo() != null && movimento.getProtocollo().trim().toUpperCase().startsWith("TEST-"));
        if (!testLabel) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Pulizia riservata a movimenti F24 con nota o protocollo che iniziano esattamente con TEST-.");
        }
        if (movimento.getStato() != StatoMovimentoF24.DA_VERIFICARE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Solo un movimento F24 TEST ancora da verificare può essere annullato con la pulizia test.");
        }
        return annulla(id, motivo);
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
