package com.example.gestionale_auto.economia;

import java.math.BigDecimal;

public record SimulazioneRequest(Long veicoloId, BigDecimal prezzoAcquisto, BigDecimal spese, BigDecimal prezzoVendita) {}
