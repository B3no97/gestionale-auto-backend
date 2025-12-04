/*
 * ImmagineGalleriaDTO.java - STANDARDIZED VERSION
 * DTO per response immagini galleria
 */
package com.example.gestionale_auto.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ImmagineGalleriaDTO {
    
    @JsonProperty("autoId")
    private Long autoId;
    
    @JsonProperty("urlImmagine")
    private String urlImmagine;
    
    @JsonProperty("ordine")
    private Integer ordine;
    
    @JsonProperty("nomeFile")
    private String nomeFile;
    
    @JsonProperty("dimensioneBytes")
    private Long dimensioneBytes;
    
    // Costruttore semplificato
    public ImmagineGalleriaDTO(Long autoId, String urlImmagine, Integer ordine) {
        this.autoId = autoId;
        this.urlImmagine = urlImmagine;
        this.ordine = ordine;
    }
}