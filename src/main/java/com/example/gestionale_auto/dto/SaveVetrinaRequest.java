// ========================================
// FILE 1: SaveVetrinaRequest.java
// Path: src/main/java/com/example/gestionale_auto/dto/SaveVetrinaRequest.java
// ========================================

package com.example.gestionale_auto.dto;

import lombok.Data;
import java.math.BigDecimal;

@Data
public class SaveVetrinaRequest {
    private Long auto_id;
    private String descrizione;
    private BigDecimal prezzo_vendita;
    private String immagine_principale;

    public SaveVetrinaRequest() {}

    public SaveVetrinaRequest(Long auto_id, String descrizione, BigDecimal prezzo_vendita, String immagine_principale) {
        this.auto_id = auto_id;
        this.descrizione = descrizione;
        this.prezzo_vendita = prezzo_vendita;
        this.immagine_principale = immagine_principale;
    }
}