package com.example.gestionale_auto.dto;

import java.math.BigDecimal;

/** Dati minimi per la tabella del gestionale, senza caricare la galleria. */
public record AutoVetrinaRiepilogoDTO(
    Long autoId,
    BigDecimal prezzoVendita,
    Boolean pubblicata
) {
}
