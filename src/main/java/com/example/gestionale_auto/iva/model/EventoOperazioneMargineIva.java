package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "iva_operazioni_margine_eventi", schema = "gestionale_auto",
       indexes = @Index(name = "idx_iva_margine_evento", columnList = "operazione_id, creato_il"))
@Getter
@Setter
@NoArgsConstructor
public class EventoOperazioneMargineIva {
    public enum Tipo {
        CREAZIONE,
        VALIDAZIONE,
        STORNO
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "operazione_id", nullable = false)
    private OperazioneMargineIva operazione;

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
