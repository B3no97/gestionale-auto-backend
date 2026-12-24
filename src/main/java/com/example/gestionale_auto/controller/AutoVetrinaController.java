/*
 * AutoVetrinaController.java - FIXED VERSION
 * ✅ SOLO endpoint JSON attivo
 */
package com.example.gestionale_auto.controller;

import com.example.gestionale_auto.dto.*;
import com.example.gestionale_auto.exception.NotFoundException;
import com.example.gestionale_auto.service.AutoVetrinaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.access.prepost.PreAuthorize;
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
        log.info("Getting all published auto");
        List<AutoVetrinaDTO> vetrine = vetrinaService.getAllPubblicate();
        if (isStaff(authentication)) {
            return ResponseEntity.ok(vetrine);
        }

        // Visitatori del sito: la targa non serve alla vetrina e non va esposta pubblicamente.
        // La risposta è uguale per tutti, quindi può essere messa in cache (browser/CDN) per 1 minuto.
        vetrine.forEach(v -> v.setTarga(null));
        return ResponseEntity.ok()
            .cacheControl(CacheControl.maxAge(60, TimeUnit.SECONDS).cachePublic())
            .body(vetrine);
    }

    /** True se la richiesta arriva da un utente autenticato (gestionale), false per i visitatori. */
    private boolean isStaff(Authentication authentication) {
        return authentication != null
            && authentication.isAuthenticated()
            && !(authentication instanceof AnonymousAuthenticationToken);
    }

    /** Endpoint riservato al gestionale: evita una richiesta per ogni veicolo. */
    @GetMapping("/gestionale")
    @PreAuthorize("isFullyAuthenticated()")
    public ResponseEntity<List<AutoVetrinaRiepilogoDTO>> getAllForGestionale() {
        return ResponseEntity.ok(vetrinaService.getAllForGestionale());
    }

    @GetMapping("/{autoId}")
    public ResponseEntity<?> getById(@PathVariable Long autoId, Authentication authentication) {
        log.info("Getting vetrina for auto: {}", autoId);
        Optional<AutoVetrinaDTO> vetrina = isStaff(authentication)
            ? vetrinaService.getById(autoId)
            : vetrinaService.getByIdPubblicabile(autoId);
        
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
     * POST /api/vetrina/pubblicazione - Salva dati e galleria in modo atomico
     */
    @PostMapping(path = "/pubblicazione", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> saveVetrinaCompleta(@RequestBody SaveVetrinaRequest request) {
        try {
            if (request == null || request.getAutoId() == null) {
                return ResponseEntity.badRequest().body(new ErrorResponse("autoId è obbligatorio"));
            }
            if (request.getDescrizione() == null || request.getDescrizione().isBlank()
                    || request.getDescrizione().length() > 2000) {
                return ResponseEntity.badRequest().body(new ErrorResponse("La descrizione è obbligatoria (massimo 2000 caratteri)"));
            }
            if (request.getPrezzoVendita() == null || request.getPrezzoVendita().signum() <= 0) {
                return ResponseEntity.badRequest().body(new ErrorResponse("Il prezzo di vendita deve essere maggiore di zero"));
            }
            if (request.getImmagini() == null || request.getImmagini().isEmpty()
                    || request.getImmagini().size() > 20) {
                return ResponseEntity.badRequest().body(new ErrorResponse("La galleria deve contenere da 1 a 20 immagini"));
            }
            if (request.getImmaginePrincipale() == null || request.getImmaginePrincipale().isBlank()) {
                return ResponseEntity.badRequest().body(new ErrorResponse("L'immagine principale è obbligatoria"));
            }

            vetrinaService.saveVetrinaCompleta(
                request.getAutoId(),
                request.getDescrizione(),
                request.getPrezzoVendita(),
                request.getImmaginePrincipale(),
                request.getCategoria(),
                request.getImmagini()
            );

            return ResponseEntity.ok(new SuccessResponse("Vetrina salvata e pubblicata con successo"));
        } catch (NotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(new ErrorResponse(e.getMessage()));
        } catch (Exception e) {
            log.error("Errore durante il salvataggio della vetrina per auto {}", request == null ? null : request.getAutoId(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("Errore durante il salvataggio della vetrina"));
        }
    }

    /**
     * Endpoint legacy mantenuto per compatibilità con le versioni precedenti del frontend.
     * Le nuove versioni devono usare POST /pubblicazione per salvare dati e galleria insieme.
     */
    @Deprecated
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> saveVetrinaData(@RequestBody SaveVetrinaRequest request) {
        try {
            if (request == null || request.getAutoId() == null) {
                return ResponseEntity.badRequest().body(new ErrorResponse("autoId è obbligatorio"));
            }
            if (request.getDescrizione() == null || request.getDescrizione().isBlank()
                    || request.getDescrizione().length() > 2000) {
                return ResponseEntity.badRequest().body(new ErrorResponse("La descrizione è obbligatoria (massimo 2000 caratteri)"));
            }
            if (request.getPrezzoVendita() == null || request.getPrezzoVendita().signum() <= 0) {
                return ResponseEntity.badRequest().body(new ErrorResponse("Il prezzo di vendita deve essere maggiore di zero"));
            }

            vetrinaService.saveVetrinaData(
                request.getAutoId(),
                request.getDescrizione(),
                request.getPrezzoVendita(),
                request.getImmaginePrincipale(),
                request.getCategoria()
            );
            return ResponseEntity.ok(new SuccessResponse("Dati vetrina salvati con successo"));
        } catch (NotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(new ErrorResponse(e.getMessage()));
        } catch (Exception e) {
            log.error("Errore durante il salvataggio legacy della vetrina", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("Errore durante il salvataggio dei dati vetrina"));
        }
    }

    @PostMapping("/{autoId}/immagini")
    public ResponseEntity<?> saveGalleriaImmagini(
            @PathVariable Long autoId,
            @RequestBody List<ImmagineGalleriaRequest> immagini) {

        if (immagini == null || immagini.isEmpty() || immagini.size() > 20) {
            return ResponseEntity.badRequest()
                .body(new ErrorResponse("La galleria deve contenere da 1 a 20 immagini"));
        }

        for (ImmagineGalleriaRequest immagine : immagini) {
            if (immagine == null || !autoId.equals(immagine.getAutoId())) {
                return ResponseEntity.badRequest()
                    .body(new ErrorResponse("autoId non corrispondente o immagine non valida"));
            }
        }

        try {
            vetrinaService.saveGalleriaImmaginiFromUrls(autoId, immagini);
            return ResponseEntity.ok(new SuccessResponse("Galleria salvata con successo"));
        } catch (NotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(new ErrorResponse(e.getMessage()));
        } catch (Exception e) {
            log.error("Errore salvataggio galleria per auto {}", autoId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("Errore durante il salvataggio della galleria"));
        }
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
            String url = vetrinaService.uploadSingleImage(autoId, file, index);
            return ResponseEntity.ok(new UploadImageResponse(url));
        } catch (NotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(new ErrorResponse(e.getMessage()));
        } catch (IOException e) {
            log.error("Errore upload immagine per auto {}", autoId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("Errore durante il caricamento dell'immagine"));
        }
    }

    /**
     * Elimina immagini appena caricate ma non associate a una pubblicazione completata.
     */
    @DeleteMapping("/{autoId}/upload")
    public ResponseEntity<?> deleteUploadedImages(
            @PathVariable Long autoId,
            @RequestBody List<String> urls) {
        try {
            vetrinaService.deleteUploadedImages(autoId, urls);
            return ResponseEntity.noContent().build();
        } catch (NotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(new ErrorResponse(e.getMessage()));
        } catch (IOException e) {
            log.warn("Pulizia upload temporanei non completata per auto {}", autoId);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("Impossibile eliminare tutte le immagini temporanee"));
        }
    }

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
                .body(new ErrorResponse("Errore durante l'eliminazione delle immagini"));
        } catch (RuntimeException e) {
            log.error("❌ Vetrina not found", e);
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse("Vetrina non trovata"));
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
