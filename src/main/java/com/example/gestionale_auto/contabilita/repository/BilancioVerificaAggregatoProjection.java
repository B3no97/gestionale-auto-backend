package com.example.gestionale_auto.contabilita.repository;

import com.example.gestionale_auto.contabilita.model.ClasseConto;

import java.math.BigDecimal;

public interface BilancioVerificaAggregatoProjection {
    Long getContoId();
    String getCodice();
    String getDescrizione();
    ClasseConto getClasse();
    BigDecimal getAperturaDare();
    BigDecimal getAperturaAvere();
    BigDecimal getMovimentiDare();
    BigDecimal getMovimentiAvere();
}
