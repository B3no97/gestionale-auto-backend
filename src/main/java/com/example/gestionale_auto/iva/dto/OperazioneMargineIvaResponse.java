package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.MetodoMargine;
import com.example.gestionale_auto.iva.model.StatoOperazioneMargineIva;
import com.example.gestionale_auto.iva.model.TipoOperazioneMargineIva;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record OperazioneMargineIvaResponse(
    Long id,
    Long autoId,
    String targa,
    String veicolo,
    Long documentoId,
    String numeroDocumento,
    LocalDate dataDocumento,
    TipoOperazioneMargineIva tipo,
    LocalDate dataOperazione,
    Integer annoProtocollo,
    Long numeroProtocollo,
    BigDecimal importoLordo,
    BigDecimal aliquotaIva,
    String riferimentoRiga,
    String note,
    StatoOperazioneMargineIva stato,
    MetodoMargine metodoMargineSnapshot,
    String riferimentoNormativo,
    String creataDa,
    String validataDa,
    Instant validataIl
) {}
