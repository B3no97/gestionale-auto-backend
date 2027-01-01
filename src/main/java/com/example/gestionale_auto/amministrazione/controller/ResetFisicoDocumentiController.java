package com.example.gestionale_auto.amministrazione.controller;

import com.example.gestionale_auto.amministrazione.service.ResetFisicoDocumentiService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import com.example.gestionale_auto.amministrazione.service.ResetAdminAuthorizationService;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.Map;

@RestController
@RequestMapping("/api/amministrazione/reset-fisico-documenti")
@RequiredArgsConstructor
@PreAuthorize("@resetAdminAuthorizationService.isAdmin(authentication)")
public class ResetFisicoDocumentiController {
    private final ResetFisicoDocumentiService reset;
    private final ResetAdminAuthorizationService resetAdminAuthorization;

    /**
     * Esposizione minimale del permesso corrente per la UI.
     * La verifica è server-side e usa lo stesso criterio degli endpoint protetti.
     */
    @GetMapping("/accesso")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Boolean> accesso(Authentication authentication) {
        return Map.of("admin", resetAdminAuthorization.isAdmin(authentication));
    }

    @GetMapping("/anteprima")
    public Map<String, Object> anteprima() {
        return reset.anteprima();
    }

    @GetMapping(value = "/backup", produces = "application/zip")
    public ResponseEntity<StreamingResponseBody> backup(@RequestParam(required = false) String previewToken) {
        String proof = reset.preparaBackupProof(previewToken);
        StreamingResponseBody body = output -> reset.backupTo(previewToken, proof, output);
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("application/zip"))
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename("vecto-backup-documenti.zip", StandardCharsets.UTF_8).build().toString())
            .header(HttpHeaders.CACHE_CONTROL, "private, no-store, max-age=0")
            .header("X-Vecto-Backup-Proof", proof)
            .header("X-Vecto-Backup-Complete", "streaming-manifest-v2")
            .header("X-Vecto-Backup-Manifest", "manifest.json")
            .header("X-Vecto-Backup-SHA256", "INTERNAL_FILE_HASHES")
            .header("X-Content-Type-Options", "nosniff")
            .body(body);
    }

    @PostMapping("/esegui")
    public Map<String, Object> esegui(@RequestBody Map<String, String> request) {
        return reset.esegui(request == null ? null : request.get("conferma"),
            request == null ? null : request.get("previewToken"),
            request == null ? null : request.get("backupSha256"));
    }

    @PostMapping("/retry-storage")
    public Map<String, Object> retryStorage(@RequestBody Map<String, Object> request) {
        @SuppressWarnings("unchecked")
        java.util.List<String> paths = request == null ? null : (java.util.List<String>) request.get("paths");
        String token = request == null ? null : (String) request.get("retryToken");
        return reset.retryStorage(paths, token);
    }
}