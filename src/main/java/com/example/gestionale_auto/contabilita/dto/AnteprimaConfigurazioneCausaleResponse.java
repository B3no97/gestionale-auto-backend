package com.example.gestionale_auto.contabilita.dto;

import java.math.BigDecimal;
import java.util.List;

public record AnteprimaConfigurazioneCausaleResponse(
    String chiaveGruppo,
    long documenti,
    long idonei,
    long bloccati,
    BigDecimal totaleAggregato,
    String valuta,
    Long causaleId,
    String codiceCausale,
    Integer versioneCausale,
    int quadrati,
    int nonQuadrati,
    BigDecimal dareAggregato,
    BigDecimal avereAggregato,
    List<String> quadrature,
    boolean autocontabilizzazioneAttiva,
    List<String> contiProposti,
    List<String> esempiAggregati,
    List<String> effetti,
    List<String> blocchi,
    boolean applicabile
) {}
