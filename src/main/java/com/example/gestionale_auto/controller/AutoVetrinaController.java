/*
 * AutoVetrinaController.java - FIXED VERSION WITH CAMELCASE
 * ✅ Usa camelCase per tutti i campi (autoId, prezzoVendita, ecc.)
 * ✅ Compatibile con il frontend Angular
 */
package com.example.gestionale_auto.controller;

import com.example.gestionale_auto.dto.*;
import com.example.gestionale_auto.service.AutoVetrinaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/vetrina")
@RequiredArgsConstructor
@Slf4j
@CrossOrigin(origins = "*")
public class AutoVetrinaController {

    private final AutoVetrinaService vetrinaService;

    /**
     * GET /api/vetrina - Lista tutte le auto pubblicate (PUBBLICO)
     */
    @GetMapping
    public ResponseEntity<List<AutoVetrinaDTO>> getAllPubblicate() {
        log.info("Getting all published auto");
        List<AutoVetrinaDTO> vetrine = vetrinaService.getAllPubblicate();
        return ResponseEntity.ok(vetrine);
    }

    /**
     * ✅ GET /api/vetrina/{autoId} - Dettaglio vetrina
     * Ritorna 404 se non esiste
     */
    @GetMapping("/{autoId}")
    public ResponseEntity<?> getById(@PathVariable Long autoId) {
        log.info("Getting vetrina for auto: {}", autoId);
        
        Optional<AutoVetrinaDTO> vetrina = vetrinaService.getById(autoId);
        
        if (vetrina.isEmpty()) {
            log.debug("Vetrina not found for auto: {}", autoId);
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse("Vetrina non trovata per questa auto"));
        }
        
        return ResponseEntity.ok(vetrina.get());
    }

    /**
     * ✅ POST /api/vetrina - Salva SOLO dati vetrina (senza upload immagini)
     * Usato dal frontend Angular per salvare descrizione + prezzo + immagine principale
     * IMPORTANTE: Accetta camelCase (autoId, prezzoVendita, immaginePrincipale)
     */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> saveVetrinaData(@RequestBody SaveVetrinaRequest request) {
        try {
            log.info("📥 Saving vetrina data for auto: {}", request.getAutoId());
            log.debug("Request details: descrizione={}, prezzoVendita={}, immaginePrincipale={}", 
                request.getDescrizione(), 
                request.getPrezzoVendita(), 
                request.getImmaginePrincipale());
            
            // ✅ Validazione
            if (request.getAutoId() == null) {
                log.error("❌ autoId is null");
                return ResponseEntity.badRequest()
                    .body(new ErrorResponse("autoId è obbligatorio"));
            }
            
            if (request.getDescrizione() == null || request.getDescrizione().trim().isEmpty()) {
                log.error("❌ descrizione is null or empty");
                return ResponseEntity.badRequest()
                    .body(new ErrorResponse("descrizione è obbligatoria"));
            }
            
            if (request.getPrezzoVendita() == null) {
                log.error("❌ prezzoVendita is null");
                return ResponseEntity.badRequest()
                    .body(new ErrorResponse("prezzoVendita è obbligatorio"));
            }
            
            // ✅ Salva nel database
            vetrinaService.saveVetrinaData(
                request.getAutoId(),
                request.getDescrizione(),
                request.getPrezzoVendita(),
                request.getImmaginePrincipale()
            );
            
            log.info("✅ Vetrina data saved successfully for auto: {}", request.getAutoId());
            return ResponseEntity.ok(new SuccessResponse("Dati vetrina salvati con successo"));
            
        } catch (Exception e) {
            log.error("❌ Error saving vetrina data", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("Errore salvataggio: " + e.getMessage()));
        }
    }

    /**
     * ✅ POST /api/vetrina/{autoId}/immagini - Salva galleria immagini
     * Usato dal frontend Angular dopo aver caricato le immagini su Supabase
     * IMPORTANTE: Accetta camelCase (autoId, urlImmagine, nomeFile, dimensioneBytes)
     */
    @PostMapping("/{autoId}/immagini")
    public ResponseEntity<?> saveGalleriaImmagini(
            @PathVariable Long autoId,
            @RequestBody List<ImmagineGalleriaRequest> immagini) {
        
        try {
            log.info("📥 Saving {} images for auto: {}", immagini.size(), autoId);
            
            // ✅ Validazione
            if (immagini == null || immagini.isEmpty()) {
                log.error("❌ No images provided");
                return ResponseEntity.badRequest()
                    .body(new ErrorResponse("Nessuna immagine fornita"));
            }
            
            // Verifica che tutti i record abbiano autoId corretto
            for (ImmagineGalleriaRequest img : immagini) {
                if (!autoId.equals(img.getAutoId())) {
                    log.error("❌ Mismatch autoId: path={}, body={}", autoId, img.getAutoId());
                    return ResponseEntity.badRequest()
                        .body(new ErrorResponse("autoId non corrispondente"));
                }
            }
            
            // ✅ Salva nel database
            vetrinaService.saveGalleriaImmaginiFromUrls(autoId, immagini);
            
            log.info("✅ Gallery saved successfully for auto: {}", autoId);
            return ResponseEntity.ok(new SuccessResponse("Galleria salvata con successo"));
            
        } catch (Exception e) {
            log.error("❌ Error saving gallery for auto: {}", autoId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("Errore salvataggio galleria: " + e.getMessage()));
        }
    }

    /**
     * POST /api/vetrina (MULTIPART) - Crea/Aggiorna vetrina con upload immagini
     * [Manteniamo questo per compatibilità futura o uso diretto]
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> createOrUpdate(
            @RequestParam("autoId") Long autoId,
            @RequestParam("descrizione") String descrizione,
            @RequestParam("prezzoVendita") String prezzoVendita,
            @RequestParam(value = "immaginePrincipale", required = false) String immaginePrincipale,
            @RequestParam(value = "pubblicata", defaultValue = "true") boolean pubblicata,
            @RequestParam(value = "files", required = false) List<MultipartFile> files) {
        
        try {
            log.info("Creating/Updating vetrina for auto: {}", autoId);
            
            AutoVetrinaCreateRequest request = new AutoVetrinaCreateRequest();
            request.setAutoId(autoId);
            request.setDescrizione(descrizione);
            request.setPrezzoVendita(new java.math.BigDecimal(prezzoVendita));
            request.setImmaginePrincipale(immaginePrincipale);
            request.setPubblicata(pubblicata);

            AutoVetrinaDTO result = vetrinaService.createOrUpdate(request, files);
            return ResponseEntity.status(HttpStatus.CREATED).body(result);
            
        } catch (IOException e) {
            log.error("Error uploading images", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("Errore upload immagini: " + e.getMessage()));
        } catch (Exception e) {
            log.error("Error creating vetrina", e);
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("Errore creazione vetrina: " + e.getMessage()));
        }
    }

    /**
     * POST /api/vetrina/{autoId}/upload - Upload singola immagine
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
                .body(new ErrorResponse("Errore upload: " + e.getMessage()));
        }
    }

    /**
     * DELETE /api/vetrina/{autoId} - Elimina vetrina
     */
    @DeleteMapping("/{autoId}")
    public ResponseEntity<?> delete(@PathVariable Long autoId) {
        try {
            log.info("🗑️ Deleting vetrina for auto: {}", autoId);
            vetrinaService.delete(autoId);
            log.info("✅ Vetrina deleted successfully");
            return ResponseEntity.noContent().build();
        } catch (IOException e) {
            log.error("❌ Error deleting vetrina images", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("Errore eliminazione immagini: " + e.getMessage()));
        } catch (RuntimeException e) {
            log.error("❌ Vetrina not found", e);
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse("Vetrina non trovata"));
        }
    }

    /**
     * GET /api/vetrina/{autoId}/check - Verifica se auto ha vetrina
     */
    @GetMapping("/{autoId}/check")
    public ResponseEntity<CheckVetrinaResponse> checkHasVetrina(@PathVariable Long autoId) {
        log.info("Checking if auto {} has vetrina", autoId);
        CheckVetrinaResponse response = vetrinaService.checkHasVetrina(autoId);
        return ResponseEntity.ok(response);
    }

    /**
     * PATCH /api/vetrina/{autoId}/pubblicata - Aggiorna stato pubblicazione
     */
    @PatchMapping("/{autoId}/pubblicata")
    public ResponseEntity<?> updatePubblicata(
            @PathVariable Long autoId,
            @RequestParam boolean pubblicata) {
        
        try {
            log.info("Updating pubblicata status for auto {}: {}", autoId, pubblicata);
            vetrinaService.updatePubblicata(autoId, pubblicata);
            return ResponseEntity.ok(new SuccessResponse("Stato aggiornato"));
        } catch (RuntimeException e) {
            log.error("Vetrina not found", e);
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse("Vetrina non trovata"));
        }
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