package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "iva_differimenti_trimestrali",
    uniqueConstraints = @UniqueConstraint(name = "uk_iva_differimento_liquidazione", columnNames = "liquidazione_id"),
    indexes = {
        @Index(name = "idx_iva_differimento_anno_trimestre", columnList = "anno,trimestre"),
        @Index(name = "idx_iva_differimento_stato_scadenza", columnList = "stato,scadenza")
    })
@Getter
@Setter
@NoArgsConstructor
public class IvaDifferimentoTrimestrale {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "liquidazione_id", nullable = false)
    private LiquidazionePeriodicaIva liquidazione;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "liquidazione_riscossione_id")
    private LiquidazionePeriodicaIva liquidazioneRiscossione;

    @Column(nullable = false)
    private Integer anno;

    @Column(nullable = false)
    private Integer trimestre;

    @Column(name = "importo_periodo", nullable = false, precision = 15, scale = 2)
    private BigDecimal importoPeriodo;

    @Column(name = "importo_riportato", nullable = false, precision = 15, scale = 2)
    private BigDecimal importoRiportato;

    @Column(name = "importo_aggregato", nullable = false, precision = 15, scale = 2)
    private BigDecimal importoAggregato;

    @Column(name = "importo_da_versare", nullable = false, precision = 15, scale = 2)
    private BigDecimal importoDaVersare;

    @Column(nullable = false, length = 40)
    private String stato;

    @Column(length = 4)
    private String codiceTributo;

    @Column
    private LocalDate scadenza;

    @Column(name = "liquidazioni_origine_json", columnDefinition = "TEXT")
    private String liquidazioniOrigineJson;

    @Column(name = "hash_snapshot", nullable = false, length = 64)
    private String hashSnapshot;

    @Column(name = "creato_da", nullable = false, length = 150)
    private String creatoDa;

    @Column(name = "creato_il", nullable = false, updatable = false)
    private Instant creatoIl;

    @Column(name = "modificato_il", nullable = false)
    private Instant modificatoIl;

    @Version
    private Long versione;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        creatoIl = now;
        modificatoIl = now;
    }

    @PreUpdate
    void onUpdate() { modificatoIl = Instant.now(); }
}
