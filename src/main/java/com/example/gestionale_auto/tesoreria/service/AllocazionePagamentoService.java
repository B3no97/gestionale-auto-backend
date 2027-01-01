package com.example.gestionale_auto.tesoreria.service;

import com.example.gestionale_auto.tesoreria.model.AllocazionePagamento;
import com.example.gestionale_auto.tesoreria.model.MovimentoFinanziario;
import com.example.gestionale_auto.tesoreria.model.PartitaContabile;
import com.example.gestionale_auto.tesoreria.repository.AllocazionePagamentoRepository;
import com.example.gestionale_auto.tesoreria.repository.MovimentoFinanziarioRepository;
import com.example.gestionale_auto.tesoreria.repository.PartitaContabileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.Objects;

@Service @RequiredArgsConstructor
public class AllocazionePagamentoService {
 private static final BigDecimal ZERO = new BigDecimal("0.00");
 private final PartitaContabileRepository partite;
 private final MovimentoFinanziarioRepository movimenti;
 private final AllocazionePagamentoRepository allocazioni;

 @Transactional
 public AllocazionePagamento alloca(Long movimentoId, Long partitaId, BigDecimal importo, String chiaveIdempotenza, String utente, String motivo) {
  if (importo == null || importo.signum() <= 0 || importo.scale() > 2 || chiaveIdempotenza == null || chiaveIdempotenza.isBlank() || utente == null || utente.isBlank())
   throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Importo, chiave idempotenza e utente sono obbligatori; importo positivo con massimo due decimali.");
  var esistente = allocazioni.findByChiaveIdempotenza(chiaveIdempotenza);
  if (esistente.isPresent()) {
   AllocazionePagamento a = esistente.get();
   if (Objects.equals(a.getMovimento().getId(), movimentoId) && Objects.equals(a.getPartita().getId(), partitaId) && a.getImporto().compareTo(importo) == 0) return a;
   throw new ResponseStatusException(HttpStatus.CONFLICT, "Chiave idempotenza già usata per un'altra allocazione.");
  }
  MovimentoFinanziario movimento = movimenti.findByIdForUpdate(movimentoId)
   .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Movimento finanziario non trovato."));
  PartitaContabile partita = partite.findByIdForUpdate(partitaId)
   .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Partita non trovata."));
  if (movimento.getStato() != MovimentoFinanziario.Stato.REGISTRATO || partita.getStato() == PartitaContabile.Stato.ANNULLATA || partita.getStato() == PartitaContabile.Stato.CHIUSA)
   throw new ResponseStatusException(HttpStatus.CONFLICT, "Movimento o partita non allocabile nello stato corrente.");
  boolean versoCoerente = (movimento.getTipo() == MovimentoFinanziario.Tipo.INCASSO && partita.getTipo() == PartitaContabile.Tipo.CLIENTE)
   || (movimento.getTipo() == MovimentoFinanziario.Tipo.PAGAMENTO && partita.getTipo() == PartitaContabile.Tipo.FORNITORE);
  if (!versoCoerente || !Objects.equals(movimento.getAnagrafica().getId(), partita.getAnagrafica().getId()) || !movimento.getValuta().equals(partita.getValuta()))
   throw new ResponseStatusException(HttpStatus.CONFLICT, "Controparte, valuta o direzione del movimento non coerenti con la partita.");
  BigDecimal allocatoMovimento = allocazioni.sommaPerMovimento(movimentoId);
  BigDecimal allocatoPartita = allocazioni.sommaPerPartita(partitaId);
  if (allocatoMovimento.add(importo).compareTo(movimento.getImporto()) > 0 || allocatoPartita.add(importo).compareTo(partita.getImportoOriginario()) > 0)
   throw new ResponseStatusException(HttpStatus.CONFLICT, "L'allocazione supera il movimento disponibile o il residuo della partita.");
  AllocazionePagamento allocazione = new AllocazionePagamento();
  allocazione.setMovimento(movimento); allocazione.setPartita(partita); allocazione.setImporto(importo);
  allocazione.setChiaveIdempotenza(chiaveIdempotenza); allocazione.setUtenteCreazione(utente); allocazione.setMotivo(motivo);
  AllocazionePagamento salvata = allocazioni.saveAndFlush(allocazione);
  BigDecimal residuo = partita.getImportoOriginario().subtract(allocatoPartita).subtract(importo);
  partita.setStato(residuo.signum() == 0 ? PartitaContabile.Stato.CHIUSA : PartitaContabile.Stato.PARZIALE);
  return salvata;
 }
}
