package com.example.gestionale_auto.iva.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record LiquidazioneRettificaIvaResponse(
    Long id,
    Long liquidazioneId,
    Integer versione,
    LocalDate dal,
    LocalDate al,
    BigDecimal creditoPrecedente,
    BigDecimal saldo,
    BigDecimal importoDaVersare,
    BigDecimal creditoDaRiportare,
    String hashSnapshot,
    String motivo,
    String creataDa,
    Instant creataIl,
    String datiSnapshot
) {}
