package com.example.gestionale_auto.amministrazione.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

public record ImportazioneBozzaFatturaRequest(
    long versioneAttesa,
    @NotNull @Valid DocumentoRequest documento,
    @NotNull String direzione,
    Map<String, String> originiCampo
) {}
