package com.example.gestionale_auto.economia;

import java.math.BigDecimal;
import java.time.LocalDate;

public record VenditaRequest(BigDecimal prezzoVendita, LocalDate dataVendita, BigDecimal prezzoAcquisto,
                             BigDecimal spese, String descrizioneSpese) {}
