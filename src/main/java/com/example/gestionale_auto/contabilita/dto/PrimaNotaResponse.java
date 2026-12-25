package com.example.gestionale_auto.contabilita.dto;

import com.example.gestionale_auto.contabilita.model.OriginePrimaNota;
import com.example.gestionale_auto.contabilita.model.StatoPrimaNota;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record PrimaNotaResponse(
    Long id,
    LocalDate dataRegistrazione,
    String descrizione,
    Long documentoId,
    String numeroDocumento,
    OriginePrimaNota origine,
    String riferimentoOrigine,
    StatoPrimaNota stato,
    BigDecimal totaleDare,
    BigDecimal totaleAvere,
    BigDecimal differenza,
    String utenteCreazione,
    String utenteContabilizzazione,
    Instant contabilizzataIl,
    Long stornoDiId,
    Long stornoId,
    String motivoStorno,
    String motivoAnnullamento,
    String utenteAnnullamento,
    Instant annullataIl,
    List<RigaPrimaNotaResponse> righe
) {}
