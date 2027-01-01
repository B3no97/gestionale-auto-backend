package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "iva_proposte_f24_annuali",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_iva_proposta_f24_annuale_chiave", columnNames = "chiave_idempotenza"),
        @UniqueConstraint(name = "uk_iva_proposta_f24_annuale_tributo", columnNames = "chiave_univoca_tributo")
    },
    indexes = @Index(name = "idx_iva_proposta_f24_annuale_anno", columnList = "anno_riferimento,codice_tributo"))
@Getter
@Setter
@NoArgsConstructor
public class PropostaF24AnnualeIva {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "riconciliazione_annuale_id")
    private IvaRiconciliazioneAnnuale riconciliazione;

    @Column(name = "anno_riferimento", nullable = false)
    private Integer annoRiferimento;

    @Column(name = "anno_base_calcolo")
    private Integer annoBaseCalcolo;

    @Column(name = "codice_tributo", nullable = false, length = 4)
    private String codiceTributo;

    @Column(name = "metodo_calcolo", nullable = false, length = 20)
    private String metodoCalcolo;

    @Column(name = "base_calcolo", nullable = false, precision = 15, scale = 2)
    private BigDecimal baseCalcolo;

    @Column(name = "percentuale_calcolo", nullable = false, precision = 5, scale = 2)
    private BigDecimal percentualeCalcolo;

    @Column(name = "importo_proposto", nullable = false, precision = 15, scale = 2)
    private BigDecimal importoProposto;

    @Column(name = "importo_gia_versato", nullable = false, precision = 15, scale = 2)
    private BigDecimal importoGiaVersato;

    @Column(name = "riferimento_prova", nullable = false, length = 500)
    private String riferimentoProva;

    @Column(name = "hash_prova", nullable = false, length = 64)
    private String hashProva;

    @Column(name = "chiave_idempotenza", nullable = false, length = 128)
    private String chiaveIdempotenza;

    @Column(name = "chiave_univoca_tributo", length = 32)
    private String chiaveUnivocaTributo;

    @Column(nullable = false)
    private LocalDate scadenza;

    @Column(name = "creata_il", nullable = false, updatable = false)
    private Instant creataIl;

    @PrePersist
    void onCreate() { creataIl = Instant.now(); }
}
