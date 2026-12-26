package com.example.gestionale_auto.contabilita.dto;

import com.example.gestionale_auto.contabilita.model.ClasseConto;

import java.math.BigDecimal;

public record BilancioVerificaCompletoRigaResponse(
    Long contoId,
    String codice,
    String descrizione,
    ClasseConto classe,
    BigDecimal aperturaDare,
    BigDecimal aperturaAvere,
    BigDecimal movimentiDare,
    BigDecimal movimentiAvere,
    BigDecimal saldoFinaleDare,
    BigDecimal saldoFinaleAvere
) {}
