// ========================================
// FILE 2: ImmagineGalleriaRequest.java
// Path: src/main/java/com/example/gestionale_auto/dto/ImmagineGalleriaRequest.java
// ========================================

package com.example.gestionale_auto.dto;

import lombok.Data;

@Data
public class ImmagineGalleriaRequest {
    private Long auto_id;
    private String url_immagine;
    private Integer ordine;
    private String nome_file;
    private Long dimensione_bytes;

    public ImmagineGalleriaRequest() {}

    public ImmagineGalleriaRequest(Long auto_id, String url_immagine, Integer ordine) {
        this.auto_id = auto_id;
        this.url_immagine = url_immagine;
        this.ordine = ordine;
    }
}
