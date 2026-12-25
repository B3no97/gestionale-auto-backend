package com.example.gestionale_auto.contabilita.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AnnullaBozzaPrimaNotaRequest(
    @NotBlank @Size(max = 500) String motivo
) {}
