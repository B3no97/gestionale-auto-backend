package com.example.gestionale_auto.contabilita.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "periodi_contabili", schema = "gestionale_auto",
       uniqueConstraints = @UniqueConstraint(name = "uk_periodo_anno", columnNames = "anno"),
       indexes = @Index(name = "idx_periodo_date_stato", columnList = "data_inizio, data_fine, stato"))
@Getter
@Setter
@NoArgsConstructor
public class PeriodoContabile {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Integer anno;

    @Column(name = "data_inizio", nullable = false)
    private LocalDate dataInizio;

    @Column(name = "data_fine", nullable = false)
    private LocalDate dataFine;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private StatoPeriodoContabile stato = StatoPeriodoContabile.APERTO;

    @Column(name = "chiuso_il")
    private Instant chiusoIl;

    @Column(name = "chiuso_da", length = 150)
    private String chiusoDa;

    @Column(name = "creato_il", nullable = false, updatable = false)
    private Instant creatoIl;

    @Column(name = "modificato_il", nullable = false)
    private Instant modificatoIl;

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
