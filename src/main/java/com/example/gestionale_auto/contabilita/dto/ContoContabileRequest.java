package com.example.gestionale_auto.contabilita.dto;

import com.example.gestionale_auto.contabilita.model.ClasseConto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ContoContabileRequest(
    @NotBlank @Size(max = 20) String codice,
    @NotBlank @Size(max = 160) String descrizione,
    @NotNull ClasseConto classe,
    Long contoPadreId,
    Boolean movimentabile,
    Boolean attivo
) {}
