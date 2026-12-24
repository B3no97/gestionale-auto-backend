package com.example.gestionale_auto.service;

import java.time.LocalDate;
import java.time.ZoneId;

/** Regole condivise per l'ammissibilità temporale degli annunci venduti. */
public final class RegoleVetrina {

    public static final ZoneId FUSO_ORARIO = ZoneId.of("Europe/Rome");

    private RegoleVetrina() {
    }

    /** Data inclusiva: una vendita esattamente tre mesi fa è ancora ammissibile. */
    public static LocalDate dataLimiteVenditeRecenti() {
        return LocalDate.now(FUSO_ORARIO).minusMonths(3);
    }
}
