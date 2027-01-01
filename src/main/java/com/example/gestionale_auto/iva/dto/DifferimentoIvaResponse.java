package com.example.gestionale_auto.iva.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record DifferimentoIvaResponse(
    Long id,
    Long liquidazioneId,
    Long liquidazioneRiscossioneId,
    Integer anno,
    Integer trimestre,
    BigDecimal importoPeriodo,
    BigDecimal importoRiportato,
    BigDecimal importoAggregato,
    BigDecimal importoDaVersare,
    String stato,
    String codiceTributo,
    LocalDate scadenza,
    List<Long> liquidazioniOrigine,
    String hashSnapshot,
    Instant creatoIl
) {}
