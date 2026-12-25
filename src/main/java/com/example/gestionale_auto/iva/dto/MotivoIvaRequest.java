package com.example.gestionale_auto.iva.dto;

import jakarta.validation.constraints.Size;

public record MotivoIvaRequest(
    @Size(max = 1000) String motivo
) {}
