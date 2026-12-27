package com.example.gestionale_auto.contabilita.dto;

import java.math.BigDecimal;
import java.util.List;

public record GruppoCausaleDocumentoResponse(
    String chiave,
    String tipoDocumento,
    String direzione,
    String trattamento,
    long documenti,
    long bloccati,
    BigDecimal totaleAggregato,
    String valuta,
    String fingerprint,
    Long causaleSuggeritaId,
    String causaleSuggeritaCodice,
    List<String> esempiAggregati,
    List<String> blocchi
) {}
