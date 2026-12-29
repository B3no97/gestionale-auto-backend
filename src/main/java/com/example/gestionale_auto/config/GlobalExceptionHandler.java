package com.example.gestionale_auto.config;

import com.example.gestionale_auto.exception.NotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Gestione centralizzata degli errori delle API.
 * Il formato resta {"error": "..."} come negli altri controller, così il frontend non cambia.
 * Estende ResponseEntityExceptionHandler per mantenere il comportamento standard di Spring
 * sugli errori HTTP (405, 415, JSON malformato...) invece di trasformarli in 500.
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<Map<String, String>> handleNotFound(NotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", ex.getMessage()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> handleDataIntegrity(DataIntegrityViolationException ex) {
        log.warn("Violazione di integrità dei dati: {}", ex.getMostSpecificCause().getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
            "error", "Operazione non consentita: dato già presente (es. targa duplicata) oppure record collegati ad altri dati"
        ));
    }

    /** Errori del database (es. vista non valida): 500 esplicito, senza dettagli all'esterno. */
    @ExceptionHandler(org.springframework.dao.DataAccessException.class)
    public ResponseEntity<Map<String, String>> handleDataAccess(
            org.springframework.dao.DataAccessException ex, WebRequest request) {
        String diagnosticId = java.util.UUID.randomUUID().toString();
        Throwable root = ex.getMostSpecificCause();
        java.sql.SQLException sql = root instanceof java.sql.SQLException value ? value : null;
        String path = request.getDescription(false);
        log.error("Errore database diagnosticId={} path={} rootCause={} sqlState={} vendorCode={}",
            diagnosticId, path, root.getClass().getSimpleName(),
            sql == null ? "n/a" : sql.getSQLState(),
            sql == null ? "n/a" : sql.getErrorCode(), ex);

        Map<String, String> body = new LinkedHashMap<>();
        body.put("error", "Errore temporaneo del database");
        if (path != null && path.contains("/reset-fisico-documenti/")) {
            body.put("codiceDiagnostico", "RESET_DB_FAILURE");
            body.put("diagnosticId", diagnosticId);
        }
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> handleConflict(IllegalStateException ex) {
        String messaggio = ex.getMessage() != null ? ex.getMessage() : "Operazione non consentita";
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", messaggio));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleIllegalArgument(IllegalArgumentException ex) {
        String messaggio = ex.getMessage() != null ? ex.getMessage() : "Richiesta non valida";
        return ResponseEntity.badRequest().body(Map.of("error", messaggio));
    }

    /** Errori di validazione (@Valid): 400 con il dettaglio per campo. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {

        Map<String, String> campi = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
            .forEach(e -> campi.putIfAbsent(e.getField(), e.getDefaultMessage()));

        String primoErrore = campi.values().stream().findFirst().orElse("Dati non validi");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", primoErrore);
        body.put("campi", campi);
        return ResponseEntity.badRequest().body(body);
    }
}
