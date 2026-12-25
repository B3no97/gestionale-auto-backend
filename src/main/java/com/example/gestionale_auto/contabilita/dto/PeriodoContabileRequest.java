package com.example.gestionale_auto.contabilita.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record PeriodoContabileRequest(
    @NotNull Integer anno,
    @NotNull LocalDate dataInizio,
    @NotNull LocalDate dataFine
) {}
