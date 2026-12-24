/*
 * AutoVetrinaController.java - FIXED VERSION
 * ✅ SOLO endpoint JSON attivo
 */
package com.example.gestionale_auto.controller;

import com.example.gestionale_auto.dto.*;
import com.example.gestionale_auto.service.AutoVetrinaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/vetrina")
@RequiredArgsConstructor
@Slf4j
public class AutoVetrinaController {

    private final AutoVetrinaService vetrinaService;

    @GetMapping
    public ResponseEntity<List<AutoVetrinaDTO>> getAllPubblicate(Authentication authentication) {
        // Il gestionale vede anche gli annunci sospesi; il sito pubblico solo quelli pubblicati
        if (isStaff(authentication)) {
            return ResponseEntity.ok(vetrinaService.getTutte());
        }
        List<AutoVetrinaDTO> vetrine = vetrinaService.getAllPubblicate();

        // Visitatori del sito: la targa non serve alla vetrina e non va esposta pubblicamente.
        // La risposta è uguale per tutti, quindi può essere messa in cache (browser/CDN) per 1 minuto.
        vetrine.forEach(v -> v.setTarga(null));
        return ResponseEntity.ok()
            .cacheControl(CacheControl.maxAge(60, TimeUnit.SECONDS).cachePublic())
            .varyBy(HttpHeaders.AUTHORIZATION)
            .body(vetrine);
    }

    /** True se la richiesta arriva da un utente autenticato (gestionale), false per i visitatori. */
    private boolean isStaff(Authentication authentication) {
        return authentication != null
            && authentication.isAuthenticated()
            && !(authentication instanceof AnonymousAuthenticationToken);
    }

    @GetMapping("/{autoId}")
    public ResponseEntity<?> getById(@PathVariable Long autoId, Authentication authentication) {
        log.info("Getting vetrina for auto: {}", autoId);
        Optional<AutoVetrinaDTO> vetrina = vetrinaService.getById(autoId);
        
        // I visitatori non devono poter aprire (indovinando l'ID) una vetrina non pubblicata
        if (vetrina.isEmpty()
                || (!isStaff(authentication) && !Boolean.TRUE.equals(vetrina.get().getPubblicata()))) {
            log.debug("Vetrina not found for auto: {}", autoId);
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse("Vetrina non trovata per questa auto"));
        }
        
        AutoVetrinaDTO dto = vetrina.get();
        if (!isStaff(authentication)) {
            dto.setTarga(null);
        }
        return ResponseEntity.ok(dto);
    }

    /**
     * ✅ POST /api/vetrina - Salva SOLO dati vetrina (JSON)
     */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> saveVetrinaData(@RequestBody SaveVetrinaRequest request) {
        if (request.getAutoId() == null) {
            return ResponseEntity.badRequest().body(new ErrorResponse("autoId è obbligatorio"));
        }
        vetrinaService.saveVetrinaData(
            request.getAutoId(),
            request.getDescrizione(),
            request.getPrezzoVendita(),
            request.getImmaginePrincipale(),
            request.getCategoria(),
            request.getImmagini()
        );
        return ResponseEntity.ok(new SuccessResponse("Dati vetrina salvati con successo"));
    }

    /**
     * ✅ POST /api/vetrina/{autoId}/immagini - Salva galleria immagini
     */
    @PostMapping("/{autoId}/immagini")
    public ResponseEntity<?> saveGalleriaImmagini(
            @PathVariable Long autoId,
            @RequestBody List<ImmagineGalleriaRequest> immagini) {
        
        if (immagini.isEmpty()) {
            return ResponseEntity.badRequest().body(new ErrorResponse("Nessuna immagine fornita"));
        }
        if (immagini.stream().anyMatch(img -> !autoId.equals(img.getAutoId()))) {
            return ResponseEntity.badRequest().body(new ErrorResponse("autoId non corrispondente"));
        }
        vetrinaService.saveGalleriaImmaginiFromUrls(autoId, immagini);
        return ResponseEntity.ok(new SuccessResponse("Galleria salvata con successo"));
    }

    /* ========================================
     * ❌ METODO MULTIPART DISABILITATO
     * ========================================
     * Se hai bisogno del metodo MULTIPART in futuro, 
     * spostalo su un path diverso tipo /api/vetrina/multipart
     * 
    @PostMapping(
        path = "/multipart",
        consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<?> createOrUpdateMultipart(...) {
        // ... codice commentato
    }
    */

    @PostMapping("/{autoId}/upload")
    public ResponseEntity<?> uploadSingleImage(
            @PathVariable Long autoId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "index", defaultValue = "0") int index) {
        
        try {
            log.info("Uploading single image for auto: {}", autoId);
            String url = vetrinaService.uploadSingleImage(autoId, file, index);
            return ResponseEntity.ok(new UploadImageResponse(url));
        } catch (IOException e) {
            log.error("Error uploading image", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("Errore durante il caricamento dell'immagine"));
        }
    }

    @DeleteMapping("/{autoId}")
    public ResponseEntity<?> delete(@PathVariable Long autoId) {
        try {
            vetrinaService.delete(autoId);
            return ResponseEntity.noContent().build();
        } catch (IOException e) {
            log.error("❌ Error deleting vetrina images", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("Errore durante l'eliminazione delle immagini"));
        }
    }

    @GetMapping("/{autoId}/check")
    public ResponseEntity<CheckVetrinaResponse> checkHasVetrina(@PathVariable Long autoId) {
        log.info("Checking if auto {} has vetrina", autoId);
        CheckVetrinaResponse response = vetrinaService.checkHasVetrina(autoId);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{autoId}/pubblicata")
    public ResponseEntity<?> updatePubblicata(
            @PathVariable Long autoId,
            @RequestParam boolean pubblicata) {
        
        vetrinaService.updatePubblicata(autoId, pubblicata);
        return ResponseEntity.ok(new SuccessResponse("Stato aggiornato"));
    }

    // ========== CLASSI DI RISPOSTA ==========

    public static class ErrorResponse {
        private String error;

        public ErrorResponse(String error) {
            this.error = error;
        }

        public String getError() {
            return error;
        }

        public void setError(String error) {
            this.error = error;
        }
    }

    public static class SuccessResponse {
        private String message;

        public SuccessResponse(String message) {
            this.message = message;
        }

        public String getMessage() {
            return message;
        }

        public void setMessage(String message) {
            this.message = message;
        }
    }
    
    public static class UploadImageResponse {
        private String url;

        public UploadImageResponse(String url) {
            this.url = url;
        }

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }
    }
}
