package com.example.gestionale_auto.config;

import org.junit.jupiter.api.Test;
import org.springframework.dao.InvalidDataAccessResourceUsageException;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Un errore del database deve diventare un 500 esplicito, mai un 401/403. */
class GlobalExceptionHandlerDatabaseTest {

    @Test
    void erroreDatabaseRispondeConCinqueCentoSenzaDettagli() {
        var risposta = new GlobalExceptionHandler()
            .handleDataAccess(new InvalidDataAccessResourceUsageException("View references invalid table"));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, risposta.getStatusCode());
        assertFalse(risposta.getBody().get("error").contains("View"));
    }
}
