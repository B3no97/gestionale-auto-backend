package com.example.gestionale_auto.tesoreria.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "tesoreria_allocazioni_pagamento", schema = "gestionale_auto",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_tesoreria_allocazione_movimento_partita", columnNames = {"movimento_id", "partita_id"}),
        @UniqueConstraint(name = "uk_tesoreria_allocazione_idempotenza", columnNames = "chiave_idempotenza")
    }, indexes = @Index(name = "idx_tesoreria_allocazione_partita", columnList = "partita_id"))
@Getter @Setter @NoArgsConstructor
public class AllocazionePagamento {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "movimento_id", nullable = false) private MovimentoFinanziario movimento;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "partita_id", nullable = false) private PartitaContabile partita;
    @Column(nullable = false, precision = 15, scale = 2) private BigDecimal importo;
    @Column(name = "chiave_idempotenza", nullable = false, length = 100) private String chiaveIdempotenza;
    @Column(name = "utente_creazione", nullable = false, length = 100) private String utenteCreazione;
    @Column(length = 500) private String motivo;
    @Column(name = "creato_il", nullable = false, updatable = false) private Instant creatoIl;
    @PrePersist void creaTimestamp() { creatoIl = Instant.now(); }
}
