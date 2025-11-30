// ========================================
// FILE 2: ImmagineGalleriaRequest.java - VERSIONE CORRETTA
// Path: src/main/java/com/example/gestionale_auto/dto/ImmagineGalleriaRequest.java
// ========================================
package com.example.gestionale_auto.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

/**
 * DTO per salvare una singola immagine della galleria
 * ✅ Usa @JsonProperty per accettare camelCase da Angular
 * ✅ Internamente usa snake_case per compatibilità con DB MySQL
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ImmagineGalleriaRequest {
    
    // ✅ Angular invia "autoId" (camelCase) -> mappa su auto_id (snake_case)
    @JsonProperty("autoId")
    private Long auto_id;
    
    // ✅ Angular invia "urlImmagine" (camelCase) -> mappa su url_immagine (snake_case)
    @JsonProperty("urlImmagine")
    private String url_immagine;
    
    @JsonProperty("ordine")
    private Integer ordine;
    
    // ✅ Angular invia "nomeFile" (camelCase) -> mappa su nome_file (snake_case)
    @JsonProperty("nomeFile")
    private String nome_file;
    
    // ✅ Angular invia "dimensioneBytes" (camelCase) -> mappa su dimensione_bytes (snake_case)
    @JsonProperty("dimensioneBytes")
    private Long dimensione_bytes;
    
    // Getter con nome Java-friendly per il Service
    public Long getAutoId() {
        return auto_id;
    }
    
    public void setAutoId(Long auto_id) {
        this.auto_id = auto_id;
    }
    
    public String getUrlImmagine() {
        return url_immagine;
    }
    
    public void setUrlImmagine(String url_immagine) {
        this.url_immagine = url_immagine;
    }
    
    public String getNomeFile() {
        return nome_file;
    }
    
    public void setNomeFile(String nome_file) {
        this.nome_file = nome_file;
    }
    
    public Long getDimensioneBytes() {
        return dimensione_bytes;
    }
    
    public void setDimensioneBytes(Long dimensione_bytes) {
        this.dimensione_bytes = dimensione_bytes;
    }
    
    // Costruttore alternativo (mantiene compatibilità)
    public ImmagineGalleriaRequest(Long auto_id, String url_immagine, Integer ordine) {
        this.auto_id = auto_id;
        this.url_immagine = url_immagine;
        this.ordine = ordine;
    }
}