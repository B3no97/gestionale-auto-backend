package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "iva_configurazioni_storico", schema = "gestionale_auto",
       uniqueConstraints = @UniqueConstraint(name = "uk_iva_configurazione_decorrenza", columnNames = "valida_dal"),
       indexes = @Index(name = "idx_iva_configurazione_data", columnList = "valida_dal"))
@Getter
@Setter
@NoArgsConstructor
public class ConfigurazioneIvaVersione {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "partita_iva", nullable = false, length = 11)
    private String partitaIva;

    @Enumerated(EnumType.STRING)
    @Column(name = "regime_fiscale", nullable = false, length = 20)
    private ConfigurazioneIva.RegimeFiscale regimeFiscale;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_margine", nullable = false, length = 20)
    private MetodoMargine metodoMargine;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PeriodicitaIva periodicita;

    @Column(name = "valida_dal", nullable = false)
    private LocalDate validaDal;

    @Column(name = "data_opzione_metodo")
    private LocalDate dataOpzioneMetodo;

    @Column(name = "riferimento_opzione_metodo", length = 255)
    private String riferimentoOpzioneMetodo;

    @Column(length = 4000)
    private String note;

    @Column(name = "registrata_da", nullable = false, length = 150)
    private String registrataDa;

    @Column(name = "registrata_il", nullable = false, updatable = false)
    private Instant registrataIl;

    @PrePersist
    void onCreate() {
        registrataIl = Instant.now();
    }
}
