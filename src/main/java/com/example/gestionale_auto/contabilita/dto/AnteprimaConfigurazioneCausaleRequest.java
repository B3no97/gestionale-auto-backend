package com.example.gestionale_auto.contabilita.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record AnteprimaConfigurazioneCausaleRequest(
    @NotBlank String chiaveGruppo,
    @NotNull Long causaleId,
    @NotNull Integer versioneCausale,
    @NotNull Integer documentiAttesi,
    @NotBlank String fingerprintGruppo
) {}
