package com.example.gestionale_auto.contabilita.dto;

import java.math.BigDecimal;

public record PropostaContabileAutomaticaResponse(
    Long causaleId,
    String codiceCausale,
    Integer versioneCausale,
    BigDecimal confidenzaAbbinamento,
    String motivazioneAbbinamento,
    PrimaNotaResponse proposta
) {}
