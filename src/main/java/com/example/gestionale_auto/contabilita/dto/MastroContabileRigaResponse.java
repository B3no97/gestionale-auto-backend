package com.example.gestionale_auto.contabilita.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record MastroContabileRigaResponse(
    LocalDate data,
    Long primaNotaId,
    String descrizione,
    Long documentoId,
    String numeroDocumento,
    Integer numeroRiga,
    BigDecimal dare,
    BigDecimal avere,
    BigDecimal saldoProgressivo
) {}
