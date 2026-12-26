package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "iva_liquidazioni_margine_globale", schema = "gestionale_auto",
    uniqueConstraints = @UniqueConstraint(name = "uk_iva_margine_periodo", columnNames = {"dal", "al"}),
    indexes = @Index(name = "idx_iva_margine_liquidazione_stato", columnList = "stato, al"))
@Getter
@Setter
@NoArgsConstructor
public class LiquidazioneMargineGlobale {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dal", nullable = false)
    private LocalDate dal;

    @Column(name = "al", nullable = false)
    private LocalDate al;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PeriodicitaIva periodicita;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatoLiquidazioneMargineGlobale stato = StatoLiquidazioneMargineGlobale.BOZZA;

    @Column(name = "riporto_negativo_iniziale", nullable = false, precision = 15, scale = 2)
    private BigDecimal riportoNegativoIniziale = BigDecimal.ZERO;

    @Column(name = "margine_del_periodo", nullable = false, precision = 15, scale = 2)
    private BigDecimal margineDelPeriodo;

    @Column(name = "margine_dopo_riporto", nullable = false, precision = 15, scale = 2)
    private BigDecimal margineDopoRiporto;

    @Column(name = "margine_positivo_lordo", nullable = false, precision = 15, scale = 2)
    private BigDecimal marginePositivoLordo;

    @Column(name = "eccedenza_negativa_da_riportare", nullable = false, precision = 15, scale = 2)
    private BigDecimal eccedenzaNegativaDaRiportare;

    @Column(name = "dati_snapshot", columnDefinition = "LONGTEXT", nullable = false)
    private String datiSnapshot;

    @Column(name = "creata_da", nullable = false, length = 150)
    private String creataDa;

    @Column(name = "confermata_da", length = 150)
    private String confermataDa;

    @Column(name = "confermata_il")
    private Instant confermataIl;

    @Column(name = "annullata_da", length = 150)
    private String annullataDa;

    @Column(name = "annullata_il")
    private Instant annullataIl;

    @Column(name = "motivo_annullamento", length = 1000)
    private String motivoAnnullamento;

    @Column(name = "creata_il", nullable = false, updatable = false)
    private Instant creataIl;

    @Column(name = "modificata_il", nullable = false)
    private Instant modificataIl;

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
