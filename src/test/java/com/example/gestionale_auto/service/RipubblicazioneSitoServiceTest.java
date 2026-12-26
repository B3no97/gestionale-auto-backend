package com.example.gestionale_auto.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RipubblicazioneSitoServiceTest {

    private static final String HOOK = "https://api.vercel.com/v1/integrations/deploy/prj_x/token";

    @Test
    void senzaConfigurazioneNonFaNulla() {
        RipubblicazioneSitoService s = new RipubblicazioneSitoService("", 0);
        assertFalse(s.isAbilitata());
        assertFalse(s.richiediRipubblicazione());
        s.chiudi();
    }

    @Test
    void rifiutaUrlCheNonSonoDeployHookVercel() {
        RipubblicazioneSitoService s = new RipubblicazioneSitoService("https://example.com/hook", 0);
        assertFalse(s.isAbilitata());
        assertFalse(s.richiediRipubblicazione());
        s.chiudi();
    }

    @Test
    void richiesteRavvicinateVengonoRaggruppate() {
        RipubblicazioneSitoService s = new RipubblicazioneSitoService(HOOK, 3600);
        assertTrue(s.richiediRipubblicazione());
        assertFalse(s.richiediRipubblicazione());
        assertFalse(s.richiediRipubblicazione());
        s.chiudi();
    }
}
