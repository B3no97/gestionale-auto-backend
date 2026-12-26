package com.example.gestionale_auto.contabilita.dto;

import java.math.BigDecimal;

public record RigaPrimaNotaResponse(
    Long id,
    Integer numeroRiga,
    Long contoId,
    String contoCodice,
    String contoDescrizione,
    String descrizione,
    BigDecimal dare,
    BigDecimal avere,
    Long anagraficaId,
    String anagraficaDenominazione
) {}
