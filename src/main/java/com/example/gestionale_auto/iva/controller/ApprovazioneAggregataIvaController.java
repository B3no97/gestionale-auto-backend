package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.service.ApprovazioneAggregataIvaService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

/** API di approvazione esplicita, limitata a periodo e snapshot aggregato. */
@RestController
@RequestMapping("/api/iva/revisione/anteprima-aggregata")
@RequiredArgsConstructor
public class ApprovazioneAggregataIvaController {
    private final ApprovazioneAggregataIvaService service;

    @GetMapping("/approvazione")
    @PreAuthorize("hasRole('USER')")
    public Map<String, Object> anteprima(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dal,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate al) {
        return service.anteprima(dal, al);
    }

    @PostMapping("/approvazione")
    @PreAuthorize("hasRole('USER')")
    public Map<String, Object> approva(@RequestBody Map<String, Object> request) {
        return service.approva(request);
    }

    @PostMapping("/approvazione/{id}/revoca")
    @PreAuthorize("hasRole('USER')")
    public Map<String, Object> revoca(@PathVariable String id, @RequestBody Map<String, Object> request) {
        return service.revoca(id, request == null ? null : String.valueOf(request.get("motivo")));
    }
}
