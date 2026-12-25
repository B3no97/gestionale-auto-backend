package com.example.gestionale_auto.contabilita.dto;

import com.example.gestionale_auto.contabilita.model.FonteImportoContabile;
import com.example.gestionale_auto.contabilita.model.VersoContabile;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RigaCausaleContabileRequest(
    @NotNull Integer numeroRiga,
    @NotNull Long contoId,
    @NotNull FonteImportoContabile fonteImporto,
    @NotNull VersoContabile verso,
    @NotBlank @Size(max = 160) String descrizione,
    boolean associaAnagraficaDocumento
) {}
