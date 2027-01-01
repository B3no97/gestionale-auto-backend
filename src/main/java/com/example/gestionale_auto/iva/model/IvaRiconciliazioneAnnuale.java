package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "iva_riconciliazioni_annuali",
    uniqueConstraints = @UniqueConstraint(name = "uk_iva_riconciliazione_annuale_anno", columnNames = "anno"),
    indexes = @Index(name = "idx_iva_riconciliazione_annuale_stato", columnList = "stato,anno"))
@Getter
@Setter
@NoArgsConstructor
public class IvaRiconciliazioneAnnuale {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Integer anno;

    /** Saldo a debito risultante dalla dichiarazione IVA annuale, dopo acconti/crediti. */
    @Column(name = "saldo_dichiarazione", nullable = false, precision = 15, scale = 2)
    private BigDecimal saldoDichiarazione;

    /** Quota interessi trimestrali 1% inclusa nel saldo annuale (VL36), separata per il calcolo 6035. */
    @Column(name = "interessi_dichiarazione", precision = 15, scale = 2)
    private BigDecimal interessiDichiarazione;

    /** Acconto 6035 riportato nella dichiarazione annuale. */
    @Column(name = "acconto_dichiarato", nullable = false, precision = 15, scale = 2)
    private BigDecimal accontoDichiarato;

    /** Somma dei versamenti periodici dichiarati (6031/6032/6033/6034, secondo regime). */
    @Column(name = "versamenti_periodici_dichiarati", nullable = false, precision = 15, scale = 2)
    private BigDecimal versamentiPeriodiciDichiarati;

    @Column(name = "riferimento_dichiarazione", nullable = false, length = 500)
    private String riferimentoDichiarazione;

    @Column(name = "hash_dichiarazione", nullable = false, length = 64)
    private String hashDichiarazione;

    @Column(nullable = false, length = 20)
    private String stato = "DA_VERIFICARE";

    @Column(name = "motivo_conferma", length = 1000)
    private String motivoConferma;

    @Column(name = "confermata_da", length = 150)
    private String confermataDa;

    @Column(name = "confermata_il")
    private Instant confermataIl;

    @Column(name = "creata_da", nullable = false, length = 150)
    private String creataDa;

    @Column(name = "creata_il", nullable = false, updatable = false)
    private Instant creataIl;

    @Column(name = "modificata_il", nullable = false)
    private Instant modificataIl;

    @Version
    private Long versione;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        creataIl = now;
        modificataIl = now;
    }

    @PreUpdate
    void onUpdate() { modificataIl = Instant.now(); }
}
