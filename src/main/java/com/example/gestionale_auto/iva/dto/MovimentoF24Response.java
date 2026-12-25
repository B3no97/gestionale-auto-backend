package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.StatoMovimentoF24;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record MovimentoF24Response(
    Long id,
    LocalDate dataPagamento,
    String protocollo,
    String codiceTributo,
    Integer annoRiferimento,
    BigDecimal importoDebito,
    BigDecimal importoCredito,
    BigDecimal saldoNetto,
    Long liquidazioneId,
    LocalDate periodoDal,
    LocalDate periodoAl,
    StatoMovimentoF24 stato,
    String note,
    String creatoDa,
    Instant creatoIl,
    String validatoDa,
    Instant validatoIl,
    String annullatoDa,
    Instant annullatoIl,
    String motivoAnnullamento
) {}
