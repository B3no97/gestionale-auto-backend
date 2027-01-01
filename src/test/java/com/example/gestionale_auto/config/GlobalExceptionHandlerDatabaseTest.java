package com.example.gestionale_auto.config;

import org.junit.jupiter.api.Test;
import org.springframework.dao.InvalidDataAccessResourceUsageException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Un errore del database deve diventare un 500 esplicito, mai un 401/403. */
class GlobalExceptionHandlerDatabaseTest {

    @Test
    void erroreDatabaseRispondeConCinqueCentoSenzaDettagli() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/amministrazione/reset-fisico-documenti/anteprima");
        var risposta = new GlobalExceptionHandler().handleDataAccess(
            new InvalidDataAccessResourceUsageException("View references invalid table"),
            new ServletWebRequest(request));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, risposta.getStatusCode());
        assertFalse(risposta.getBody().get("error").contains("View"));
        assertEquals("RESET_DB_FAILURE", risposta.getBody().get("codiceDiagnostico"));
        assertFalse(risposta.getBody().get("diagnosticId").isBlank());
    }
}
