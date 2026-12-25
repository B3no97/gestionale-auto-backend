package com.example.gestionale_auto.contabilita.dto;

import com.example.gestionale_auto.contabilita.model.StatoPeriodoContabile;

import java.time.Instant;
import java.time.LocalDate;

public record PeriodoContabileResponse(
    Long id,
    Integer anno,
    LocalDate dataInizio,
    LocalDate dataFine,
    StatoPeriodoContabile stato,
    Instant chiusoIl,
    String chiusoDa
) {}
