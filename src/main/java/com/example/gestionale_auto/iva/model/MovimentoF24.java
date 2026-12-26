package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "iva_movimenti_f24", schema = "gestionale_auto", indexes = {
    @Index(name = "idx_iva_f24_data", columnList = "data_pagamento"),
    @Index(name = "idx_iva_f24_codice_anno", columnList = "codice_tributo, anno_riferimento"),
    @Index(name = "idx_iva_f24_liquidazione", columnList = "liquidazione_id, stato")
})
@Getter
@Setter
@NoArgsConstructor
public class MovimentoF24 {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "data_pagamento", nullable = false)
    private LocalDate dataPagamento;

    @Column(name = "protocollo", length = 100)
    private String protocollo;

    @Column(name = "codice_tributo", nullable = false, length = 10)
    private String codiceTributo;

    @Column(name = "anno_riferimento", nullable = false)
    private Integer annoRiferimento;

    @Column(name = "importo_debito", nullable = false, precision = 15, scale = 2)
    private BigDecimal importoDebito;

    @Column(name = "importo_credito", nullable = false, precision = 15, scale = 2)
    private BigDecimal importoCredito;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "liquidazione_id")
    private LiquidazionePeriodicaIva liquidazione;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatoMovimentoF24 stato = StatoMovimentoF24.DA_VERIFICARE;

    @Column(name = "note", length = 1000)
    private String note;

    @Column(name = "creato_da", nullable = false, length = 150)
    private String creatoDa;

    @Column(name = "validato_da", length = 150)
    private String validatoDa;

    @Column(name = "validato_il")
    private Instant validatoIl;

    @Column(name = "annullato_da", length = 150)
    private String annullatoDa;

    @Column(name = "annullato_il")
    private Instant annullatoIl;

    @Column(name = "motivo_annullamento", length = 1000)
    private String motivoAnnullamento;

    @Column(name = "creato_il", nullable = false, updatable = false)
    private Instant creatoIl;

    @PrePersist
    void onCreate() {
        creatoIl = Instant.now();
    }
}
