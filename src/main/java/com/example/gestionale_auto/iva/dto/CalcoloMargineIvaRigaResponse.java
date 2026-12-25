package com.example.gestionale_auto.iva.dto;

import java.math.BigDecimal;

public record CalcoloMargineIvaRigaResponse(
    Long autoId,
    String targa,
    String veicolo,
    BigDecimal totaleAcquisti,
    BigDecimal totaleVendite,
    BigDecimal totaleRiparazioni,
    BigDecimal totaleSpeseAccessorie,
    BigDecimal rettificheAcquisti,
    BigDecimal rettificheVendite,
    BigDecimal margineLordo,
    BigDecimal imponibile,
    BigDecimal imposta
) {}
