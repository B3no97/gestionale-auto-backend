package com.example.gestionale_auto.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

/**
 * DTO per salvare una singola immagine della galleria
 * ✅ Usa camelCase per tutto (campi + JSON)
 * ✅ Compatibile con Angular frontend
 * ✅ Lombok @Data genera automaticamente getter/setter corretti
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ImmagineGalleriaRequest {
    
    /**
     * ID dell'auto (FK verso tabella auto)
     * Angular invia: "autoId" → Java riceve: autoId
     */
    @JsonProperty("autoId")
    private Long autoId;
    
    /**
     * URL pubblico dell'immagine su Supabase
     * Angular invia: "urlImmagine" → Java riceve: urlImmagine
     */
    @JsonProperty("urlImmagine")
    private String urlImmagine;
    
    /**
     * Ordine di visualizzazione (1, 2, 3...)
     * Angular invia: "ordine" → Java riceve: ordine
     */
    @JsonProperty("ordine")
    private Integer ordine;
    
    /**
     * Nome del file originale
     * Angular invia: "nomeFile" → Java riceve: nomeFile
     */
    @JsonProperty("nomeFile")
    private String nomeFile;
    
    /**
     * Dimensione in bytes del file
     * Angular invia: "dimensioneBytes" → Java riceve: dimensioneBytes
     */
    @JsonProperty("dimensioneBytes")
    private Long dimensioneBytes;
    
    /**
     * Costruttore semplificato per creare immagini senza metadata
     */
    public ImmagineGalleriaRequest(Long autoId, String urlImmagine, Integer ordine) {
        this.autoId = autoId;
        this.urlImmagine = urlImmagine;
        this.ordine = ordine;
    }
}