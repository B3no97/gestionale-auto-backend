package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.service.RevisioneIvaService;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RevisioneIvaControllerSingleConfirmationTest {
    @Test
    void bloccaConfermaIvaMassivaNelProfiloPredefinito() {
        RevisioneIvaService service = mock(RevisioneIvaService.class);
        RevisioneIvaController controller = new RevisioneIvaController(service, mock(com.example.gestionale_auto.iva.service.ConfermaIvaSingolaService.class));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> controller.confermaMassiva(null));

        assertEquals(503, error.getStatusCode().value());
        assertTrue(error.getReason().contains("singolarmente"));
        verifyNoInteractions(service);
    }
}
