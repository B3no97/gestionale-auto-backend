/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.example.gestionale_auto.dto;

import com.example.gestionale_auto.model.AutoVetrinaImmagine;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AutoVetrinaImmagineDTO {

    private Long id;
    private Long autoId;
    private String urlImmagine;
    private Integer ordine;
    private String nomeFile;
    private Long dimensioneBytes;
    private LocalDateTime createdAt;

    // ===== FACTORY METHOD =====

    public static AutoVetrinaImmagineDTO fromEntity(AutoVetrinaImmagine entity) {
        AutoVetrinaImmagineDTO dto = new AutoVetrinaImmagineDTO();
        dto.setId(entity.getId());
        dto.setAutoId(entity.getAutoVetrina().getAutoId());
        dto.setUrlImmagine(entity.getUrlImmagine());
        dto.setOrdine(entity.getOrdine());
        dto.setNomeFile(entity.getNomeFile());
        dto.setDimensioneBytes(entity.getDimensioneBytes());
        dto.setCreatedAt(entity.getCreatedAt());
        return dto;
    }

    public AutoVetrinaImmagine toEntity() {
        AutoVetrinaImmagine entity = new AutoVetrinaImmagine();
        entity.setId(this.id);
        entity.setUrlImmagine(this.urlImmagine);
        entity.setOrdine(this.ordine);
        entity.setNomeFile(this.nomeFile);
        entity.setDimensioneBytes(this.dimensioneBytes);
        return entity;
    }
}