package com.example.gestionale_auto.contabilita.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PartitarioContabileRigaResponse(
    LocalDate data,
    Long primaNotaId,
    String descrizionePrimaNota,
    String contoCodice,
    String contoDescrizione,
    Integer numeroRiga,
    String descrizioneRiga,
    Long documentoId,
    String numeroDocumento,
    BigDecimal dare,
    BigDecimal avere,
    BigDecimal saldoProgressivo
) {}
