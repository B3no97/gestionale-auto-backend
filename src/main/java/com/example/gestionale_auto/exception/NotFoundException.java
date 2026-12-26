package com.example.gestionale_auto.exception;

/**
 * Risorsa non trovata. Il GlobalExceptionHandler la trasforma in una risposta HTTP 404
 * (prima le RuntimeException generiche diventavano 500).
 */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
