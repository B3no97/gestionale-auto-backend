package com.example.gestionale_auto.contabilita.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "conti_contabili", schema = "gestionale_auto",
       uniqueConstraints = @UniqueConstraint(name = "uk_conto_codice", columnNames = "codice"),
       indexes = @Index(name = "idx_conto_classe_attivo", columnList = "classe, attivo"))
@Getter
@Setter
@NoArgsConstructor
public class ContoContabile {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 20)
    private String codice;

    @Column(nullable = false, length = 160)
    private String descrizione;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private ClasseConto classe;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_partitario", length = 20)
    private TipoPartitarioConto tipoPartitario = TipoPartitarioConto.NESSUNO;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "conto_padre_id")
    private ContoContabile contoPadre;

    @Column(nullable = false)
    private boolean movimentabile = true;

    @Column(nullable = false)
    private boolean attivo = true;

    @Column(nullable = false, updatable = false)
    private Instant creatoIl;

    @Column(nullable = false)
    private Instant modificatoIl;

    public TipoPartitarioConto getTipoPartitario() {
        return tipoPartitario == null ? TipoPartitarioConto.NESSUNO : tipoPartitario;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        creatoIl = now;
        modificatoIl = now;
    }

    @PreUpdate
    void onUpdate() {
        modificatoIl = Instant.now();
    }
}
