/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.example.gestionale_auto.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "auto_vetrina")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AutoVetrina {

    @Id
    @Column(name = "auto_id")
    private Long autoId;

    @OneToOne
    @MapsId
    @JoinColumn(name = "auto_id")
    private Auto auto;

    @Column(name = "descrizione", length = 2000, nullable = false)
    private String descrizione;

    @Column(name = "prezzo_vendita", precision = 10, scale = 2, nullable = false)
    private BigDecimal prezzoVendita;

    @Column(name = "immagine_principale", length = 500)
    private String immaginePrincipale;

    @Column(name = "data_pubblicazione", nullable = false, updatable = false)
    @CreationTimestamp
    private LocalDateTime dataPubblicazione;

    @Column(name = "data_modifica")
    @UpdateTimestamp
    private LocalDateTime dataModifica;

    @Column(name = "pubblicata", nullable = false)
    private Boolean pubblicata = true;

    // Il DEFAULT nella definizione fa sì che Hibernate (ddl-auto=update) aggiunga la colonna
    // anche su una tabella già popolata: gli annunci esistenti risultano AUTO.
    @Enumerated(EnumType.STRING)
    @Column(name = "categoria", nullable = false, length = 30,
            columnDefinition = "VARCHAR(30) NOT NULL DEFAULT 'AUTO'")
    private Categoria categoria = Categoria.AUTO;

    @OneToMany(mappedBy = "autoVetrina", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("ordine ASC")
    private List<AutoVetrinaImmagine> immagini = new ArrayList<>();

    // ===== METODI HELPER =====

    public void addImmagine(AutoVetrinaImmagine immagine) {
        immagini.add(immagine);
        immagine.setAutoVetrina(this);
    }

    public void removeImmagine(AutoVetrinaImmagine immagine) {
        immagini.remove(immagine);
        immagine.setAutoVetrina(null);
    }

    public void clearImmagini() {
        immagini.clear();
    }

    // Validazione prezzo
    @PrePersist
    @PreUpdate
    private void validatePrezzoVendita() {
        if (prezzoVendita == null || prezzoVendita.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Il prezzo di vendita deve essere maggiore di zero");
        }
    }
}