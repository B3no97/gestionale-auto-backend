package com.example.gestionale_auto.contabilita.model;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "prima_nota", schema = "gestionale_auto",
       indexes = {
           @Index(name = "idx_prima_nota_data_stato", columnList = "data_registrazione, stato"),
           @Index(name = "idx_prima_nota_documento", columnList = "documento_id")
       },
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_prima_nota_idempotenza", columnNames = "chiave_idempotenza"),
           @UniqueConstraint(name = "uk_prima_nota_storno_di", columnNames = "storno_di_id")
       })
@Getter
@Setter
@NoArgsConstructor
public class PrimaNota {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "data_registrazione", nullable = false)
    private LocalDate dataRegistrazione;

    @Column(nullable = false, length = 500)
    private String descrizione;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "documento_id")
    private DocumentoAmministrativo documento;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OriginePrimaNota origine = OriginePrimaNota.MANUALE;

    @Column(name = "riferimento_origine", length = 120)
    private String riferimentoOrigine;

    @Column(name = "chiave_idempotenza", length = 180)
    private String chiaveIdempotenza;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "storno_di_id")
    private PrimaNota stornoDi;

    @OneToOne(mappedBy = "stornoDi", fetch = FetchType.LAZY)
    private PrimaNota storno;

    @Column(name = "motivo_storno", length = 500)
    private String motivoStorno;

    @Column(name = "motivo_annullamento", length = 500)
    private String motivoAnnullamento;

    @Column(name = "utente_annullamento", length = 150)
    private String utenteAnnullamento;

    @Column(name = "annullata_il")
    private Instant annullataIl;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatoPrimaNota stato = StatoPrimaNota.BOZZA;

    @Column(name = "utente_creazione", nullable = false, length = 150)
    private String utenteCreazione;

    @Column(name = "utente_contabilizzazione", length = 150)
    private String utenteContabilizzazione;

    @Column(name = "contabilizzata_il")
    private Instant contabilizzataIl;

    @Column(name = "creato_il", nullable = false, updatable = false)
    private Instant creatoIl;

    @Column(name = "modificato_il", nullable = false)
    private Instant modificatoIl;

    @OneToMany(mappedBy = "primaNota", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("numeroRiga ASC")
    private List<RigaPrimaNota> righe = new ArrayList<>();

    public void aggiungiRiga(RigaPrimaNota riga) {
        righe.add(riga);
        riga.setPrimaNota(this);
    }

    public void sostituisciRighe(List<RigaPrimaNota> nuoveRighe) {
        righe.clear();
        nuoveRighe.forEach(this::aggiungiRiga);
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
