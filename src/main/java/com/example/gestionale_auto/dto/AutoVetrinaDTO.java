/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.example.gestionale_auto.dto;

import com.example.gestionale_auto.model.AutoVetrina;
import com.example.gestionale_auto.model.Categoria;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AutoVetrinaDTO {

    private Long autoId;
    private String descrizione;
    private BigDecimal prezzoVendita;
    private String immaginePrincipale;
    private Boolean pubblicata;
    private Categoria categoria;
    private LocalDateTime dataPubblicazione;
    private LocalDateTime dataModifica;
    private List<AutoVetrinaImmagineDTO> immagini;

    // Dati auto (denormalizzati per frontend)
    private String marca;
    private String modello;
    private String targa;
    private Integer annoImmatricolazione;
    private String alimentazione;
    private Integer chilometraggio;
    private String tipoCambio;
    private Integer potenzaKw;
    private Integer cilindrataCc;
    private String colore;
    private String stato;

    // ===== FACTORY METHOD =====

    public static AutoVetrinaDTO fromEntity(AutoVetrina entity) {
        AutoVetrinaDTO dto = new AutoVetrinaDTO();
        dto.setAutoId(entity.getAutoId());
        dto.setDescrizione(entity.getDescrizione());
        dto.setPrezzoVendita(entity.getPrezzoVendita());
        dto.setImmaginePrincipale(entity.getImmaginePrincipale());
        dto.setPubblicata(entity.getPubblicata());
        dto.setCategoria(entity.getCategoria() != null ? entity.getCategoria() : Categoria.AUTO);
        dto.setDataPubblicazione(entity.getDataPubblicazione());
        dto.setDataModifica(entity.getDataModifica());

        // Converti immagini
        if (entity.getImmagini() != null) {
            dto.setImmagini(
                entity.getImmagini().stream()
                    .map(AutoVetrinaImmagineDTO::fromEntity)
                    .collect(Collectors.toList())
            );
        }

        // Dati auto
        if (entity.getAuto() != null) {
            dto.setMarca(entity.getAuto().getMarca());
            dto.setModello(entity.getAuto().getModello());
            dto.setTarga(entity.getAuto().getTarga());
            dto.setAnnoImmatricolazione(entity.getAuto().getAnnoImmatricolazione());
            dto.setAlimentazione(entity.getAuto().getCarburante());
            dto.setChilometraggio(entity.getAuto().getChilometraggio());
            dto.setTipoCambio(entity.getAuto().getCambio());
            dto.setPotenzaKw(entity.getAuto().getPotenzaKw());
            dto.setCilindrataCc(entity.getAuto().getCilindrataCc());
            dto.setColore(entity.getAuto().getColore());
            if (entity.getAuto().getStato() != null) {
                dto.setStato(entity.getAuto().getStato().name());
            }
        }

        return dto;
    }

    public AutoVetrina toEntity() {
        AutoVetrina entity = new AutoVetrina();
        entity.setAutoId(this.autoId);
        entity.setDescrizione(this.descrizione);
        entity.setPrezzoVendita(this.prezzoVendita);
        entity.setImmaginePrincipale(this.immaginePrincipale);
        entity.setPubblicata(this.pubblicata != null ? this.pubblicata : true);
        entity.setCategoria(this.categoria != null ? this.categoria : Categoria.AUTO);
        return entity;
    }
}
