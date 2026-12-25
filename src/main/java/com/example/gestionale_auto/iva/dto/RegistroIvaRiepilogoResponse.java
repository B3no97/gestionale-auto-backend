package com.example.gestionale_auto.iva.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record RegistroIvaRiepilogoResponse(
    LocalDate dal,
    LocalDate al,
    BigDecimal imponibileAcquistiOrdinari,
    BigDecimal impostaAcquisti,
    BigDecimal impostaDetraibile,
    BigDecimal imponibileVenditeOrdinarie,
    BigDecimal impostaVendite,
    BigDecimal imponibileOperazioniMargine,
    List<RegistroIvaRigaResponse> righe
) {}
