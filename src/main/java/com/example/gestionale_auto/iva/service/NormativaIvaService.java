package com.example.gestionale_auto.iva.service;

import java.time.LocalDate;
import java.math.BigDecimal;

public final class NormativaIvaService {
    private static final LocalDate DECORRENZA_TESTO_UNICO = LocalDate.of(2027, 1, 1);

    private NormativaIvaService() {}

    public static BigDecimal aliquotaMargine(LocalDate dataOperazione) {
        return new BigDecimal("22.00");
    }

    public static String riferimentoRegimeMargine(LocalDate dataOperazione) {
        return dataOperazione.isBefore(DECORRENZA_TESTO_UNICO)
            ? "D.L. 41/1995, art. 36"
            : "D.Lgs. 10/2026, art. 143";
    }

    public static String riferimentoRegistroMargine(LocalDate dataOperazione) {
        return dataOperazione.isBefore(DECORRENZA_TESTO_UNICO)
            ? "D.L. 41/1995, art. 38"
            : "D.Lgs. 10/2026, art. 145";
    }

    public static String riferimentiOperazioneMargine(LocalDate dataOperazione) {
        return "Base imponibile: " + riferimentoRegimeMargine(dataOperazione)
            + "; registro: " + riferimentoRegistroMargine(dataOperazione);
    }
}
