package com.example.gestionale_auto.contabilita.model;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "causali_contabili", schema = "gestionale_auto",
       uniqueConstraints = @UniqueConstraint(name = "uk_causale_contabile_codice", columnNames = "codice"),
       indexes = @Index(name = "idx_causale_contabile_tipo_attiva", columnList = "tipo_documento, attiva"))
@Getter
@Setter
@NoArgsConstructor
public class CausaleContabile {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String codice;

    @Column(nullable = false, length = 160)
    private String descrizione;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_documento", nullable = false, length = 30)
    private DocumentoAmministrativo.Tipo tipoDocumento;

    /**
     * Se valorizzata, la causale si applica automaticamente solo a questa controparte.
     * Se null, costituisce una regola generica di fallback per il tipo documento.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "anagrafica_id")
    private AnagraficaAmministrativa anagrafica;

    @Column(nullable = false)
    private boolean attiva = true;

    /** Abilita la contabilizzazione automatica solo per questa controparte verificata. */
    @Column(name = "autocontabilizza", nullable = false, columnDefinition = "BOOLEAN NOT NULL DEFAULT FALSE")
    private boolean autocontabilizza = false;

    @Column(nullable = false)
    private int versione = 1;

    @Column(name = "creata_il", nullable = false, updatable = false)
    private Instant creataIl;

    @Column(name = "modificata_il", nullable = false)
    private Instant modificataIl;

    @OneToMany(mappedBy = "causale", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("numeroRiga ASC")
    private List<RigaCausaleContabile> righe = new ArrayList<>();

    public void sostituisciRighe(List<RigaCausaleContabile> nuoveRighe) {
        righe.clear();
        nuoveRighe.forEach(riga -> {
            righe.add(riga);
            riga.setCausale(this);
        });
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        creataIl = now;
        modificataIl = now;
    }

    @PreUpdate
    void onUpdate() {
        modificataIl = Instant.now();
    }
}
