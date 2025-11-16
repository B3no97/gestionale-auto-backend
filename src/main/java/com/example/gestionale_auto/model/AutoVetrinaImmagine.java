/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.example.gestionale_auto.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(
    name = "auto_vetrina_immagini",
    indexes = {
        @Index(name = "idx_auto_id_ordine", columnList = "auto_id, ordine")
    }
)
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AutoVetrinaImmagine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "auto_id", nullable = false)
    @JsonIgnore
    private AutoVetrina autoVetrina;

    @Column(name = "url_immagine", length = 500, nullable = false)
    private String urlImmagine;

    @Column(name = "ordine", nullable = false)
    private Integer ordine = 0;

    @Column(name = "nome_file")
    private String nomeFile;

    @Column(name = "dimensione_bytes")
    private Long dimensioneBytes;

    @Column(name = "created_at", nullable = false, updatable = false)
    @CreationTimestamp
    private LocalDateTime createdAt;

    // ===== COSTRUTTORE HELPER =====
    
    public AutoVetrinaImmagine(String urlImmagine, Integer ordine) {
        this.urlImmagine = urlImmagine;
        this.ordine = ordine;
    }

    public AutoVetrinaImmagine(String urlImmagine, Integer ordine, String nomeFile, Long dimensioneBytes) {
        this.urlImmagine = urlImmagine;
        this.ordine = ordine;
        this.nomeFile = nomeFile;
        this.dimensioneBytes = dimensioneBytes;
    }
}