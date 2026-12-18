/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.example.gestionale_auto.controller;

import com.example.gestionale_auto.service.CloudflareR2StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 🖼️ REST CONTROLLER per gestione immagini
 * 
 * Endpoints:
 * - POST /api/images/upload - Upload diretto backend
 * - POST /api/images/presigned-url - Genera presigned URL
 * - DELETE /api/images - Elimina singola immagine
 * - DELETE /api/images/auto/{autoId} - Elimina tutte le immagini di un'auto
 * - GET /api/images/optimize - Ottimizza URL esistente
 */
@Slf4j
@RestController
@RequestMapping("/api/images")
@RequiredArgsConstructor
public class ImageController {

    // Formati ammessi per il presigned URL e relativa estensione (non si usa il nome file del client)
    private static final Map<String, String> ESTENSIONI = Map.of(
        "image/jpeg", "jpg",
        "image/jpg", "jpg",
        "image/png", "png",
        "image/webp", "webp"
    );

    private final CloudflareR2StorageService r2Service;

    /**
     * 📤 UPLOAD DIRETTO (backend riceve file)
     * 
     * Usa questo metodo se:
     * - Vuoi controllo totale sul backend
     * - Devi validare/processare immagini server-side
     * - Non ti preoccupa bandwidth backend
     * 
     * POST /api/images/upload
     * Content-Type: multipart/form-data
     * 
     * @param file File immagine
     * @param autoId ID auto
     * @param ordine Ordine immagine (default 0)
     * @return URL ottimizzata per card
     */
    @PostMapping("/upload")
    public ResponseEntity<?> uploadImage(
        @RequestParam("file") MultipartFile file,
        @RequestParam("autoId") Long autoId,
        @RequestParam(value = "ordine", defaultValue = "0") int ordine
    ) {
        try {
            log.info("📤 POST /api/images/upload - Auto: {}, Ordine: {}", autoId, ordine);

            String url = r2Service.uploadImage(file, autoId, ordine);

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("url", url);
            response.put("message", "Immagine caricata con successo");

            log.info("✅ Upload completato: {}", url);

            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            log.warn("⚠️ Validazione fallita: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of(
                "success", false,
                "error", e.getMessage()
            ));

        } catch (Exception e) {
            log.error("❌ Errore upload: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "success", false,
                "error", "Errore durante l'upload"
            ));
        }
    }

    /**
     * 🔐 GENERA PRESIGNED URL (frontend upload diretto)
     * 
     * Usa questo metodo se:
     * - Vuoi ridurre carico backend
     * - Frontend può uploadare direttamente su R2
     * - Bandwidth backend è limitato/costoso
     * 
     * POST /api/images/presigned-url
     * Content-Type: application/json
     * Body: { "autoId": 123, "ordine": 0, "contentType": "image/jpeg" }
     * 
     * @return Presigned URL per upload + URL finale worker
     */
    @PostMapping("/presigned-url")
    public ResponseEntity<?> generatePresignedUrl(@RequestBody Map<String, Object> request) {
        try {
            log.info("🔐 POST /api/images/presigned-url");

            if (request.get("autoId") == null) {
                return ResponseEntity.badRequest().body(Map.of("success", false, "error", "autoId è obbligatorio"));
            }
            Long autoId = Long.valueOf(request.get("autoId").toString());
            int ordine = Integer.parseInt(request.getOrDefault("ordine", 0).toString());
            String contentType = request.getOrDefault("contentType", "image/jpeg").toString();

            String extension = ESTENSIONI.get(contentType);
            if (extension == null) {
                return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "error", "Formato non supportato: usa JPEG, PNG o WebP"
                ));
            }

            // Genera key R2
            long timestamp = System.currentTimeMillis();
            String key = String.format("auto/%d/%d_%d.%s", autoId, timestamp, ordine, extension);

            // Genera presigned URL
            String presignedUrl = r2Service.generatePresignedUploadUrl(key, contentType);

            // URL finale worker
            String workerUrl = r2Service.getWorkerUrl(key, "card");

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("presignedUrl", presignedUrl);
            response.put("workerUrl", workerUrl);
            response.put("key", key);
            response.put("expiresIn", 300);

            log.info("✅ Presigned URL generato per: {}", key);

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("❌ Errore generazione presigned URL: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "success", false,
                "error", "Errore durante la generazione dell'URL"
            ));
        }
    }

    /**
     * 🗑️ ELIMINA SINGOLA IMMAGINE
     * 
     * DELETE /api/images?key=auto/123/img.jpg
     * oppure
     * DELETE /api/images?url=https://worker.dev/card/auto/123/img.jpg
     */
    @DeleteMapping
    public ResponseEntity<?> deleteImage(@RequestParam String keyOrUrl) {
        try {
            log.info("🗑️ DELETE /api/images - Key/URL: {}", keyOrUrl);

            // Estrai key pulita dall'URL se necessario
            String key = keyOrUrl.contains("/auto/") 
                ? keyOrUrl.substring(keyOrUrl.indexOf("/auto/") + 1)
                : keyOrUrl;

            // Si possono eliminare solo le immagini delle auto, non un oggetto qualsiasi del bucket
            if (!key.startsWith("auto/") || key.contains("..")) {
                return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "error", "Chiave immagine non valida"
                ));
            }
            r2Service.deleteImage(key);

            log.info("✅ Immagine eliminata: {}", key);

            return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Immagine eliminata con successo"
            ));

        } catch (Exception e) {
            log.error("❌ Errore eliminazione: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "success", false,
                "error", "Errore durante l'eliminazione"
            ));
        }
    }

    /**
     * 🗑️ ELIMINA TUTTE LE IMMAGINI DI UN'AUTO
     * 
     * DELETE /api/images/auto/123
     */
    @DeleteMapping("/auto/{autoId}")
    public ResponseEntity<?> deleteImagesForAuto(@PathVariable Long autoId) {
        try {
            log.info("🗑️ DELETE /api/images/auto/{} - Eliminazione multipla", autoId);

            r2Service.deleteImagesForAuto(autoId);

            log.info("✅ Tutte le immagini eliminate per auto {}", autoId);

            return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Tutte le immagini eliminate con successo"
            ));

        } catch (Exception e) {
            log.error("❌ Errore eliminazione multipla: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "success", false,
                "error", "Errore durante l'eliminazione"
            ));
        }
    }

    /**
     * 🔗 OTTIMIZZA URL ESISTENTE
     * 
     * GET /api/images/optimize?url=...&preset=carousel
     * 
     * Converte URL da un contesto all'altro
     * (es: da "card" a "carousel")
     */
    @GetMapping("/optimize")
    public ResponseEntity<?> optimizeUrl(
        @RequestParam String url,
        @RequestParam(defaultValue = "card") String preset
    ) {
        try {
            log.info("🔗 GET /api/images/optimize - URL: {}, Preset: {}", url, preset);

            String optimizedUrl = r2Service.getOptimizedUrl(url, preset);

            return ResponseEntity.ok(Map.of(
                "success", true,
                "originalUrl", url,
                "optimizedUrl", optimizedUrl,
                "preset", preset
            ));

        } catch (Exception e) {
            log.error("❌ Errore ottimizzazione URL: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "success", false,
                "error", "Errore durante l'ottimizzazione"
            ));
        }
    }

    /**
     * 🏥 HEALTH CHECK
     */
    @GetMapping("/health")
    public ResponseEntity<?> health() {
        return ResponseEntity.ok(Map.of(
            "status", "UP",
            "service", "Cloudflare R2 Image Service"
        ));
    }
}