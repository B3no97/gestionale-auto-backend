package com.example.gestionale_auto.contabilita.dto;

import java.math.BigDecimal;

public record PropostaContabileAutomaticaResponse(
    Long causaleId,
    String codiceCausale,
    Integer versioneCausale,
    BigDecimal confidenzaAbbinamento,
    String motivazioneAbbinamento,
    PrimaNotaResponse proposta,
    boolean autocontabilizza
) {
    public PropostaContabileAutomaticaResponse(Long causaleId, String codiceCausale,
            Integer versioneCausale, BigDecimal confidenzaAbbinamento,
            String motivazioneAbbinamento, PrimaNotaResponse proposta) {
        this(causaleId, codiceCausale, versioneCausale, confidenzaAbbinamento,
            motivazioneAbbinamento, proposta, false);
    }
}
