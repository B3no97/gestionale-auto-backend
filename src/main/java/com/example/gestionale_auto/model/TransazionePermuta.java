/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.example.gestionale_auto.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "transazioni_permuta")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TransazionePermuta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "auto_venduta_id", nullable = false, unique = true)
    private Long autoVendutaId;

    @Column(name = "auto_ricevuta_id", nullable = false, unique = true)
    private Long autoRicevutaId;

    @Column(name = "movimento_vendita_id", nullable = false)
    private Long movimentoVenditaId;

    @Column(name = "data_transazione", nullable = false)
    private LocalDate dataTransazione;

    @Column(name = "prezzo_vendita", nullable = false, precision = 10, scale = 2)
    private BigDecimal prezzoVendita;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    // Relazioni JPA (opzionali, se vuoi caricare le entità correlate)
    
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "auto_venduta_id", insertable = false, updatable = false)
    private Auto autoVenduta;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "auto_ricevuta_id", insertable = false, updatable = false)
    private Auto autoRicevuta;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "movimento_vendita_id", insertable = false, updatable = false)
    private Movimento movimentoVendita;
}