package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "iva_calcoli_margine_righe", schema = "gestionale_auto",
       indexes = @Index(name = "idx_iva_calcolo_margine_riga", columnList = "calcolo_id, auto_id"))
@Getter
@Setter
@NoArgsConstructor
public class CalcoloMargineIvaRiga {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "calcolo_id", nullable = false)
    private CalcoloMargineIva calcolo;

    @Column(name = "auto_id", nullable = false)
    private Long autoId;

    @Column(name = "targa_snapshot", nullable = false, length = 20)
    private String targaSnapshot;

    @Column(name = "veicolo_snapshot", nullable = false, length = 160)
    private String veicoloSnapshot;

    @Column(name = "totale_acquisti", nullable = false, precision = 15, scale = 2)
    private BigDecimal totaleAcquisti;

    @Column(name = "totale_vendite", nullable = false, precision = 15, scale = 2)
    private BigDecimal totaleVendite;

    @Column(name = "totale_riparazioni", nullable = false, precision = 15, scale = 2)
    private BigDecimal totaleRiparazioni;

    @Column(name = "totale_spese_accessorie", nullable = false, precision = 15, scale = 2)
    private BigDecimal totaleSpeseAccessorie;

    @Column(name = "rettifiche_acquisti", nullable = false, precision = 15, scale = 2)
    private BigDecimal rettificheAcquisti;

    @Column(name = "rettifiche_vendite", nullable = false, precision = 15, scale = 2)
    private BigDecimal rettificheVendite;

    @Column(name = "margine_lordo", nullable = false, precision = 15, scale = 2)
    private BigDecimal margineLordo;

    @Column(name = "imponibile", nullable = false, precision = 15, scale = 2)
    private BigDecimal imponibile;

    @Column(name = "imposta", nullable = false, precision = 15, scale = 2)
    private BigDecimal imposta;
}
