package com.example.gestionale_auto.dto;

import com.example.gestionale_auto.model.Categoria;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * DTO per salvare i dati base della vetrina
 * ✅ Usa camelCase per tutto (campi + JSON)
 * ✅ Compatibile con Angular frontend
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SaveVetrinaRequest {
    
    /**
     * ID dell'auto (FK verso tabella auto)
     * Angular invia: "autoId"
     * Java riceve: autoId
     */
    @JsonProperty("autoId")
    private Long autoId;
    
    /**
     * Descrizione dell'auto per la vetrina
     * Angular invia: "descrizione"
     * Java riceve: descrizione
     */
    @JsonProperty("descrizione")
    private String descrizione;
    
    /**
     * Prezzo di vendita dell'auto
     * Angular invia: "prezzoVendita"
     * Java riceve: prezzoVendita
     */
    @JsonProperty("prezzoVendita")
    private BigDecimal prezzoVendita;
    
    /**
     * URL dell'immagine principale
     * Angular invia: "immaginePrincipale"
     * Java riceve: immaginePrincipale
     */
    @JsonProperty("immaginePrincipale")
    private String immaginePrincipale;

    /**
     * Categoria dell'annuncio (AUTO, MOTO, CERCHI_IN_LEGA, ALTRO).
     * Opzionale: se assente, un nuovo annuncio è AUTO e uno esistente mantiene la categoria attuale.
     * Un valore non valido viene rifiutato con 400 da Jackson/GlobalExceptionHandler.
     */
    @JsonProperty("categoria")
    private Categoria categoria;

    /**
     * URL della galleria, nell'ordine di visualizzazione (la prima è la principale).
     * Opzionale: se presente, dati e foto vengono salvati insieme in un'unica transazione.
     */
    @JsonProperty("immagini")
    private List<String> immagini;
}
