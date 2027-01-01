package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "iva_proposte_f24",
    uniqueConstraints = @UniqueConstraint(name = "uk_iva_proposta_f24_idempotenza", columnNames = "chiave_idempotenza"),
    indexes = @Index(name = "idx_iva_proposta_f24_liquidazione", columnList = "liquidazione_id"))
@Getter
@Setter
@NoArgsConstructor
public class PropostaF24Iva {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "liquidazione_id", nullable = false)
    private LiquidazionePeriodicaIva liquidazione;

    @Column(name = "chiave_idempotenza", nullable = false, length = 120, unique = true)
    private String chiaveIdempotenza;

    @Column(name = "codice_tributo", nullable = false, length = 4)
    private String codiceTributo;

    @Column(name = "anno_riferimento", nullable = false)
    private Integer annoRiferimento;

    @Column(name = "imposta_base", nullable = false, precision = 15, scale = 2)
    private BigDecimal impostaBase;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal interessi;

    @Column(name = "importo_totale", nullable = false, precision = 15, scale = 2)
    private BigDecimal importoTotale;

    @Column(name = "hash_liquidazione", nullable = false, length = 64)
    private String hashLiquidazione;

    @Column(name = "scadenza")
    private LocalDate scadenza;

    @Column(name = "acconto_6035_applicato", nullable = false, precision = 15, scale = 2)
    private BigDecimal acconto6035Applicato = BigDecimal.ZERO;

    @Column(name = "creata_il", nullable = false, updatable = false)
    private Instant creataIl;

    @PrePersist void onCreate() { creataIl = Instant.now(); }
}
