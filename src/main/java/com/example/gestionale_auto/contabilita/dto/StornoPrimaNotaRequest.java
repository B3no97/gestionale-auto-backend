package com.example.gestionale_auto.contabilita.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record StornoPrimaNotaRequest(
    @NotNull LocalDate dataRegistrazione,
    @NotBlank @Size(max = 500) String motivo
) {}
