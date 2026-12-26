package com.example.gestionale_auto.contabilita.dto;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;

import java.time.Instant;
import java.util.List;

public record CausaleContabileResponse(
    Long id,
    String codice,
    String descrizione,
    DocumentoAmministrativo.Tipo tipoDocumento,
    Long anagraficaId,
    String anagraficaDenominazione,
    boolean attiva,
    int versione,
    Instant creataIl,
    Instant modificataIl,
    List<RigaCausaleContabileResponse> righe,
    boolean autocontabilizza
) {}
