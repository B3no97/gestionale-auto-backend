package com.example.gestionale_auto.audit.controller;

import com.example.gestionale_auto.audit.service.AuditAnomalieService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/audit/anomalie")
@RequiredArgsConstructor
public class AuditAnomalieController {
    private final AuditAnomalieService service;

    @GetMapping
    public Map<String, Object> analizza(@RequestParam LocalDate dal, @RequestParam LocalDate al) {
        return service.analizza(dal, al);
    }
}
