package com.example.gestionale_auto.contabilita.controller;

import com.example.gestionale_auto.contabilita.dto.AnteprimaConfigurazioneCausaleRequest;
import com.example.gestionale_auto.contabilita.dto.AnteprimaConfigurazioneCausaleResponse;
import com.example.gestionale_auto.contabilita.dto.GruppoCausaleDocumentoResponse;
import com.example.gestionale_auto.contabilita.service.ConfigurazioneCausaliGruppoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/contabilita/causali/gruppi")
@RequiredArgsConstructor
public class ConfigurazioneCausaliGruppoController {
    private final ConfigurazioneCausaliGruppoService service;

    @GetMapping
    public List<GruppoCausaleDocumentoResponse> gruppi() {
        return service.gruppi();
    }

    @PostMapping("/anteprima")
    public AnteprimaConfigurazioneCausaleResponse anteprima(
            @Valid @RequestBody AnteprimaConfigurazioneCausaleRequest request) {
        return service.anteprima(request);
    }
}
