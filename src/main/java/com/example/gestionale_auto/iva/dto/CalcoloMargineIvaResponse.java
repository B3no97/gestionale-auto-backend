package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.MetodoMargine;
import com.example.gestionale_auto.iva.model.StatoCalcoloMargineIva;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record CalcoloMargineIvaResponse(
    Long id,
    LocalDate dal,
    LocalDate al,
    MetodoMargine metodoMargine,
    StatoCalcoloMargineIva stato,
    BigDecimal aliquotaIva,
    BigDecimal totaleAcquisti,
    BigDecimal totaleVendite,
    BigDecimal totaleRiparazioni,
    BigDecimal totaleSpeseAccessorie,
    BigDecimal rettificheAcquisti,
    BigDecimal rettificheVendite,
    BigDecimal marginePeriodo,
    BigDecimal margineNegativoPregresso,
    BigDecimal margineImponibileLordo,
    BigDecimal imponibile,
    BigDecimal imposta,
    BigDecimal margineNegativoRiportabile,
    String riferimentoNormativo,
    String noteApertura,
    String creatoDa,
    String confermatoDa,
    Instant confermatoIl,
    String stornatoDa,
    Instant stornatoIl,
    String motivoStorno,
    List<Long> operazioniIds,
    List<CalcoloMargineIvaRigaResponse> righe
) {}
