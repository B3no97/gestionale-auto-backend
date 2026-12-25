package com.example.gestionale_auto.iva.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record LiquidazionePeriodicaIvaProspettoResponse(
    LocalDate dal,
    LocalDate al,
    String periodicita,
    BigDecimal ivaVenditeOrdinarie,
    BigDecimal ivaMargine,
    BigDecimal ivaVenditeTotali,
    BigDecimal ivaDetraibile,
    BigDecimal creditoPrecedente,
    BigDecimal saldo,
    BigDecimal importoDaVersare,
    BigDecimal creditoDaRiportare,
    List<RegistroIvaRigaResponse> righeRegistro,
    String avvertenza
) {}
