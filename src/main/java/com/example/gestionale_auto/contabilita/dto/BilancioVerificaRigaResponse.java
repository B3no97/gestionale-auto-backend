package com.example.gestionale_auto.contabilita.dto;

import com.example.gestionale_auto.contabilita.model.ClasseConto;

import java.math.BigDecimal;

public record BilancioVerificaRigaResponse(
    Long contoId,
    String codice,
    String descrizione,
    ClasseConto classe,
    BigDecimal totaleDare,
    BigDecimal totaleAvere,
    BigDecimal saldoDare,
    BigDecimal saldoAvere
) {}
