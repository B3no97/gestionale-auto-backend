// ========================================
// FILE 1: SaveVetrinaRequest.java - VERSIONE CORRETTA
// Path: src/main/java/com/example/gestionale_auto/dto/SaveVetrinaRequest.java
// ========================================
package com.example.gestionale_auto.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import java.math.BigDecimal;

/**
 * DTO per salvare i dati base della vetrina
 * ✅ Usa @JsonProperty per accettare camelCase da Angular
 * ✅ Internamente usa snake_case per compatibilità con DB MySQL
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SaveVetrinaRequest {
    
    // ✅ Angular invia "autoId" (camelCase) -> mappa su auto_id (snake_case)
    @JsonProperty("autoId")
    private Long auto_id;
    
    @JsonProperty("descrizione")
    private String descrizione;
    
    // ✅ Angular invia "prezzoVendita" (camelCase) -> mappa su prezzo_vendita (snake_case)
    @JsonProperty("prezzoVendita")
    private BigDecimal prezzo_vendita;
    
    // ✅ Angular invia "immaginePrincipale" (camelCase) -> mappa su immagine_principale (snake_case)
    @JsonProperty("immaginePrincipale")
    private String immagine_principale;
    
    // Getter con nome Java-friendly per il Service
    public Long getAutoId() {
        return auto_id;
    }
    
    public void setAutoId(Long auto_id) {
        this.auto_id = auto_id;
    }
    
    public BigDecimal getPrezzoVendita() {
        return prezzo_vendita;
    }
    
    public void setPrezzoVendita(BigDecimal prezzo_vendita) {
        this.prezzo_vendita = prezzo_vendita;
    }
    
    public String getImmaginePrincipale() {
        return immagine_principale;
    }
    
    public void setImmaginePrincipale(String immagine_principale) {
        this.immagine_principale = immagine_principale;
    }
}