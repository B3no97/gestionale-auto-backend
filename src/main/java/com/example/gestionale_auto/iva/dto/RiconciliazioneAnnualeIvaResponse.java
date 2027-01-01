package com.example.gestionale_auto.iva.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record RiconciliazioneAnnualeIvaResponse(
    Long id,
    Integer anno,
    BigDecimal saldoDichiarazione,
    BigDecimal interessiDichiarazione,
    BigDecimal accontoDichiarato,
    BigDecimal versamentiPeriodiciDichiarati,
    BigDecimal accontoF24Riconciliato,
    BigDecimal versamentiPeriodiciF24Riconciliati,
    String riferimentoDichiarazione,
    String hashDichiarazione,
    String stato,
    String motivoConferma,
    String confermataDa,
    Instant confermataIl
) {}
