package com.example.gestionale_auto.contabilita.dto;

import com.example.gestionale_auto.contabilita.model.OriginePrimaNota;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record PrimaNotaRequest(
    @NotNull LocalDate dataRegistrazione,
    @NotBlank @Size(max = 500) String descrizione,
    Long documentoId,
    @NotNull OriginePrimaNota origine,
    @Size(max = 120) String riferimentoOrigine,
    @Size(max = 180) String chiaveIdempotenza,
    @NotNull @Size(min = 2, max = 200) List<@Valid RigaPrimaNotaRequest> righe
) {}
