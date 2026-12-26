package com.example.gestionale_auto.iva.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NormativaIvaServiceTest {
    @Test
    void usaIlRiferimentoDelDl41FinoAl31Dicembre2026() {
        LocalDate data = LocalDate.of(2026, 12, 31);
        assertEquals("D.L. 41/1995, art. 36", NormativaIvaService.riferimentoRegimeMargine(data));
        assertEquals("D.L. 41/1995, art. 38", NormativaIvaService.riferimentoRegistroMargine(data));
    }

    @Test
    void usaIlTestoUnicoIvaDalPrimoGennaio2027() {
        LocalDate data = LocalDate.of(2027, 1, 1);
        assertEquals("D.Lgs. 10/2026, art. 143", NormativaIvaService.riferimentoRegimeMargine(data));
        assertEquals("D.Lgs. 10/2026, art. 145", NormativaIvaService.riferimentoRegistroMargine(data));
    }
}
