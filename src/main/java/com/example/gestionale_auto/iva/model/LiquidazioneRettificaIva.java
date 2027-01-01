package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Append-only snapshot of a correction to a confirmed periodic VAT liquidation. */
@Entity
@Table(name = "iva_liquidazioni_rettifiche",
    uniqueConstraints = @UniqueConstraint(name = "uk_iva_liq_rettifica_versione",
        columnNames = {"liquidazione_id", "versione"}),
    indexes = {
        @Index(name = "idx_iva_liq_rettifica_periodo", columnList = "periodo_dal, periodo_al"),
        @Index(name = "idx_iva_liq_rettifica_liquidazione", columnList = "liquidazione_id, versione")
    })
@Getter
@Setter
@NoArgsConstructor
public class LiquidazioneRettificaIva {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "liquidazione_id", nullable = false)
    private LiquidazionePeriodicaIva liquidazione;

    @Column(nullable = false)
    private Integer versione;

    @Column(name = "periodo_dal", nullable = false)
    private LocalDate periodoDal;

    @Column(name = "periodo_al", nullable = false)
    private LocalDate periodoAl;

    @Column(name = "credito_precedente", nullable = false, precision = 15, scale = 2)
    private BigDecimal creditoPrecedente;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal saldo;

    @Column(name = "importo_da_versare", nullable = false, precision = 15, scale = 2)
    private BigDecimal importoDaVersare;

    @Column(name = "credito_da_riportare", nullable = false, precision = 15, scale = 2)
    private BigDecimal creditoDaRiportare;

    @Column(name = "dati_snapshot", columnDefinition = "LONGTEXT", nullable = false)
    private String datiSnapshot;

    @Column(name = "hash_snapshot", nullable = false, length = 64)
    private String hashSnapshot;

    @Column(nullable = false, length = 1000)
    private String motivo;

    @Column(name = "creata_da", nullable = false, length = 150)
    private String creataDa;

    @Column(name = "creata_il", nullable = false, updatable = false)
    private Instant creataIl;

    @PrePersist
    void onCreate() { creataIl = Instant.now(); }
}
