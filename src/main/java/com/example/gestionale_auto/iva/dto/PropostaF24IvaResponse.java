package com.example.gestionale_auto.iva.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record PropostaF24IvaResponse(
    Long id, Long liquidazioneId, String codiceTributo, Integer annoRiferimento,
    BigDecimal impostaBase, BigDecimal interessi, BigDecimal importoTotale,
    String hashLiquidazione, Instant creataIl, LocalDate scadenza, BigDecimal acconto6035Applicato
) {}
