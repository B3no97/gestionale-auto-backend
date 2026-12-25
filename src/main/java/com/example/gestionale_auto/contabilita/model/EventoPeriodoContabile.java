package com.example.gestionale_auto.contabilita.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "periodi_contabili_eventi", schema = "gestionale_auto",
       indexes = @Index(name = "idx_periodo_evento_data", columnList = "periodo_id, creato_il"))
@Getter
@Setter
@NoArgsConstructor
public class EventoPeriodoContabile {
    public enum Tipo {
        CREAZIONE,
        CHIUSURA,
        RIAPERTURA
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "periodo_id", nullable = false)
    private PeriodoContabile periodo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Tipo tipo;

    @Column(nullable = false, length = 150)
    private String utente;

    @Column(length = 1000)
    private String motivo;

    @Column(name = "creato_il", nullable = false, updatable = false)
    private Instant creatoIl;

    @PrePersist
    void onCreate() {
        creatoIl = Instant.now();
    }
}
