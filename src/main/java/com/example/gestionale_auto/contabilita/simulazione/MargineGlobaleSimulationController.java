package com.example.gestionale_auto.contabilita.simulazione;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/contabilita/simulazioni")
@RequiredArgsConstructor
public class MargineGlobaleSimulationController {
    private final MargineGlobaleSimulator simulator;

    /** Endpoint stateless: non salva configurazioni, causali, movimenti o scritture. */
    @PostMapping("/margine-globale-trimestrale")
    public MargineGlobaleSimulator.Risultato simula(@RequestBody MargineGlobaleSimulator.Richiesta richiesta) {
        return simulator.simula(richiesta);
    }
}
