package com.example.gestionale_auto.amministrazione.controller;

import com.example.gestionale_auto.amministrazione.service.ResetCodaImportazioniService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/amministrazione/reset-coda-importazioni")
@RequiredArgsConstructor
@PreAuthorize("@resetAdminAuthorizationService.isAdmin(authentication)")
public class ResetCodaImportazioniController {
    private final ResetCodaImportazioniService reset;

    @GetMapping("/anteprima")
    public Map<String,Object> anteprima() {
        return reset.anteprima();
    }

    @PostMapping("/esegui")
    public Map<String,Object> esegui(@RequestBody Map<String,String> request) {
        return reset.esegui(request == null ? null : request.get("conferma"),
            request == null ? null : request.get("previewToken"));
    }

    @PostMapping("/retry-storage")
    public Map<String,Object> retryStorage(@RequestBody Map<String,String> request) {
        return reset.retryStorage(request == null ? null : request.get("retryToken"));
    }
}