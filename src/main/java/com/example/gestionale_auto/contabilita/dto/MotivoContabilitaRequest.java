package com.example.gestionale_auto.contabilita.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MotivoContabilitaRequest(
    @NotBlank @Size(max = 1000) String motivo
) {}
