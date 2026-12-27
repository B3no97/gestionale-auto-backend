package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "iva_registrazioni_eventi", schema = "gestionale_auto",
       indexes = @Index(name = "idx_iva_evento_registrazione", columnList = "registrazione_id, creato_il"))
@Getter
@Setter
@NoArgsConstructor
public class EventoRegistrazioneIva {
    public enum Tipo {
        CREAZIONE_BOZZA,
        MODIFICA_DATI,
        VALIDAZIONE,
        RIAPERTURA,
        ANNULLAMENTO,
        STORNO
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "registrazione_id", nullable = false)
    private RegistrazioneIva registrazione;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private Tipo tipo;

    @Column(name = "utente", nullable = false, length = 150)
    private String utente;

    @Column(name = "motivo", length = 1000)
    private String motivo;

    @Column(name = "dati_precedenti", columnDefinition = "LONGTEXT")
    private String datiPrecedenti;

    @Column(name = "dati_successivi", columnDefinition = "LONGTEXT")
    private String datiSuccessivi;

    @Column(name = "creato_il", nullable = false, updatable = false)
    private Instant creatoIl;

    @PrePersist
    void onCreate() {
        creatoIl = Instant.now();
    }
}
