package com.example.gestionale_auto.iva.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record RegistroIvaRiepilogoResponse(
    LocalDate dal,
    LocalDate al,
    BigDecimal baseDocumentiAcquistoNonMargine,
    BigDecimal impostaAcquisti,
    BigDecimal impostaDetraibile,
    BigDecimal baseDocumentiVenditaNonMargine,
    BigDecimal impostaVenditeOrdinarie,
    BigDecimal totaleRiepiloghiVenditeMargine,
    List<RegistroIvaRigaResponse> righe
) {}
