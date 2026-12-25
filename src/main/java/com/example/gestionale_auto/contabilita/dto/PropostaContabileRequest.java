package com.example.gestionale_auto.contabilita.dto;

import jakarta.validation.constraints.NotNull;

public record PropostaContabileRequest(
    @NotNull Long causaleId
) {}
