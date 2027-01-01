package com.example.gestionale_auto.iva.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record PropostaF24AnnualeIvaResponse(
    Long id,
    Integer annoRiferimento,
    Integer annoBaseCalcolo,
    String codiceTributo,
    String metodoCalcolo,
    BigDecimal baseCalcolo,
    BigDecimal percentualeCalcolo,
    BigDecimal importoProposto,
    BigDecimal importoGiaVersato,
    String riferimentoProva,
    String hashProva,
    LocalDate scadenza,
    Instant creataIl
) {}
