package com.example.gestionale_auto.iva.model;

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
@Table(name = "iva_registrazioni", 
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_iva_registrazione_documento", columnNames = "documento_id"),
           @UniqueConstraint(name = "uk_iva_reg_protocollo", columnNames = {"registro_protocollo", "anno_protocollo", "numero_protocollo"})
       },
       indexes = {
           @Index(name = "idx_iva_registrazione_data", columnList = "data_registrazione"),
           @Index(name = "idx_iva_registrazione_stato", columnList = "stato")
       })
@Getter
@Setter
@NoArgsConstructor
public class RegistrazioneIva {
    public enum Direzione {
        ACQUISTO,
        VENDITA,
        DA_VERIFICARE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "documento_id", nullable = false, unique = true)
    private DocumentoAmministrativo documento;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Direzione direzione = Direzione.DA_VERIFICARE;

    @Column(name = "data_registrazione", nullable = false)
    private LocalDate dataRegistrazione;

    @Column(name = "data_ricezione")
    private LocalDate dataRicezione;

    @Column(name = "data_competenza_detrazione")
    private LocalDate dataCompetenzaDetrazione;

    @Column(name = "registro_protocollo", length = 12)
    private String registroProtocollo;

    @Column(name = "anno_protocollo")
    private Integer annoProtocollo;

    @Column(name = "numero_protocollo")
    private Long numeroProtocollo;

    @Column(name = "tipo_documento_xml", length = 10)
    private String tipoDocumentoXml;

    @Column(length = 3, nullable = false)
    private String valuta = "EUR";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatoRegistrazioneIva stato = StatoRegistrazioneIva.DA_VERIFICARE;

    @Column(name = "avvisi", columnDefinition = "TEXT")
    private String avvisi;

    @Column(name = "creato_il", nullable = false, updatable = false)
    private Instant creatoIl;

    @Column(name = "modificato_il", nullable = false)
    private Instant modificatoIl;

    @OneToMany(mappedBy = "registrazione", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("numeroRiga ASC")
    private List<RigaRegistrazioneIva> righe = new ArrayList<>();

    public void aggiungiRiga(RigaRegistrazioneIva riga) {
        righe.add(riga);
        riga.setRegistrazione(this);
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
