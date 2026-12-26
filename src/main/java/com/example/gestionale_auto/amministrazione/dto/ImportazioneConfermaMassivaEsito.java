package com.example.gestionale_auto.amministrazione.dto;

import java.util.List;

public record ImportazioneConfermaMassivaEsito(int richiesti, int registrati, int giaRegistrati,
                                                int bloccati, int errori, List<Elemento> elementi) {
    public record Elemento(Long id, String esito, Long documentoId, String motivazione) {}
}
