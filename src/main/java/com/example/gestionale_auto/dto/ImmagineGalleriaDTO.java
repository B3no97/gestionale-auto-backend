/*
 * ImmagineGalleriaDTO.java
 * DTO per ricevere immagini già caricate dal frontend
 */
package com.example.gestionale_auto.dto;

import lombok.Data;

@Data
public class ImmagineGalleriaDTO {
    private Long auto_id;
    private String url_immagine;
    private Integer ordine;
    private String nome_file;
    private Long dimensione_bytes;

    // Costruttori
    public ImmagineGalleriaDTO() {}

    public ImmagineGalleriaDTO(Long auto_id, String url_immagine, Integer ordine) {
        this.auto_id = auto_id;
        this.url_immagine = url_immagine;
        this.ordine = ordine;
    }
}