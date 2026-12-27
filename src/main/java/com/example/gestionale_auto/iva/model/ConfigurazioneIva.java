package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "iva_configurazioni", schema = "gestionale_auto")
@Getter
@Setter
@NoArgsConstructor
public class ConfigurazioneIva {
    public enum RegimeFiscale {
        DA_VERIFICARE,
        MARGINE,
        ORDINARIO,
        MISTO
    }

    /** Configurazione singleton: VECTO gestisce attualmente una sola impresa. */
    @Id
    private Long id = 1L;

    @Column(name = "partita_iva", nullable = false, length = 11)
    private String partitaIva = "02774460204";

    @Enumerated(EnumType.STRING)
    @Column(name = "regime_fiscale", nullable = false, length = 20)
    private RegimeFiscale regimeFiscale = RegimeFiscale.MARGINE;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_margine", nullable = false, length = 20)
    private MetodoMargine metodoMargine = MetodoMargine.DA_VERIFICARE;

    @Enumerated(EnumType.STRING)
    @Column(name = "periodicita", nullable = false, length = 20)
    private PeriodicitaIva periodicita = PeriodicitaIva.DA_VERIFICARE;

    @Enumerated(EnumType.STRING)
    @Column(name = "regime_versamento_trimestrale", nullable = false, length = 30)
    private RegimeVersamentoTrimestrale regimeVersamentoTrimestrale = RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542;

    @Enumerated(EnumType.STRING)
    @Column(name = "stato", nullable = false, length = 20)
    private StatoConfigurazioneIva stato = StatoConfigurazioneIva.DA_CONFERMARE;

    @Column(name = "valida_dal")
    private LocalDate validaDal;

    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(name = "creato_il", nullable = false, updatable = false)
    private Instant creatoIl;

    @Column(name = "modificato_il", nullable = false)
    private Instant modificatoIl;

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
