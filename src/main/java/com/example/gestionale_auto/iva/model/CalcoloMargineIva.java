package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.HashSet;

@Entity
@Table(name = "iva_calcoli_margine", schema = "gestionale_auto",
       uniqueConstraints = @UniqueConstraint(name = "uk_iva_calcolo_margine_periodo", columnNames = {"data_inizio", "data_fine"}),
       indexes = @Index(name = "idx_iva_calcolo_margine_stato", columnList = "stato, data_fine"))
@Getter
@Setter
@NoArgsConstructor
public class CalcoloMargineIva {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "data_inizio", nullable = false)
    private LocalDate dataInizio;

    @Column(name = "data_fine", nullable = false)
    private LocalDate dataFine;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_margine", nullable = false, length = 20)
    private MetodoMargine metodoMargine;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private StatoCalcoloMargineIva stato = StatoCalcoloMargineIva.BOZZA;

    @Column(name = "aliquota_iva", nullable = false, precision = 5, scale = 2)
    private BigDecimal aliquotaIva;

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

    @Column(name = "margine_periodo", nullable = false, precision = 15, scale = 2)
    private BigDecimal marginePeriodo;

    @Column(name = "margine_negativo_pregresso", nullable = false, precision = 15, scale = 2)
    private BigDecimal margineNegativoPregresso;

    @Column(name = "margine_imponibile_lordo", nullable = false, precision = 15, scale = 2)
    private BigDecimal margineImponibileLordo;

    @Column(name = "imponibile", nullable = false, precision = 15, scale = 2)
    private BigDecimal imponibile;

    @Column(name = "imposta", nullable = false, precision = 15, scale = 2)
    private BigDecimal imposta;

    @Column(name = "margine_negativo_riportabile", nullable = false, precision = 15, scale = 2)
    private BigDecimal margineNegativoRiportabile;

    @Column(name = "riferimento_normativo", nullable = false, length = 100)
    private String riferimentoNormativo;

    @Column(name = "note_apertura", length = 1000)
    private String noteApertura;

    @Column(name = "snapshot_operazioni", columnDefinition = "LONGTEXT")
    private String snapshotOperazioni;

    @Column(name = "creato_da", nullable = false, length = 150)
    private String creatoDa;

    @Column(name = "confermato_da", length = 150)
    private String confermatoDa;

    @Column(name = "confermato_il")
    private Instant confermatoIl;

    @Column(name = "stornato_da", length = 150)
    private String stornatoDa;

    @Column(name = "stornato_il")
    private Instant stornatoIl;

    @Column(name = "motivo_storno", length = 1000)
    private String motivoStorno;

    @Column(name = "creato_il", nullable = false, updatable = false)
    private Instant creatoIl;

    @Column(name = "modificato_il", nullable = false)
    private Instant modificatoIl;

    @OneToMany(mappedBy = "calcolo", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("targaSnapshot ASC")
    private List<CalcoloMargineIvaRiga> righe = new ArrayList<>();

    @ManyToMany
    @JoinTable(name = "iva_calcoli_margine_operazioni", schema = "gestionale_auto",
        joinColumns = @JoinColumn(name = "calcolo_id"),
        inverseJoinColumns = @JoinColumn(name = "operazione_id"),
        uniqueConstraints = @UniqueConstraint(name = "uk_iva_calcolo_operazione", columnNames = {"calcolo_id", "operazione_id"}))
    private Set<OperazioneMargineIva> operazioni = new HashSet<>();

    public void aggiungiRiga(CalcoloMargineIvaRiga riga) {
        righe.add(riga);
        riga.setCalcolo(this);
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
