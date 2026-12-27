package com.example.gestionale_auto.amministrazione.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "importazioni_documentali", schema = "gestionale_auto",
       indexes = {
           @Index(name = "idx_importazione_stato_data", columnList = "stato, creato_il"),
           @Index(name = "idx_importazione_sha256", columnList = "sha256")
       })
@Getter
@Setter
@NoArgsConstructor
public class ImportazioneDocumentale {
    public enum Stato { DA_REVISIONARE, REGISTRATA, IGNORATA, ERRORE, ARCHIVIATA }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "nome_originale", nullable = false, length = 255)
    private String nomeOriginale;

    @Column(name = "tipo_contenuto", nullable = false, length = 100)
    private String tipoContenuto;

    @Column(name = "dimensione_bytes", nullable = false)
    private long dimensioneBytes;

    @Column(name = "sha256", length = 64)
    private String sha256;

    @Column(name = "percorso_storage", length = 500)
    private String percorsoStorage;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private Stato stato = Stato.DA_REVISIONARE;

    @Lob
    @Column(name = "anteprima_json", columnDefinition = "LONGTEXT")
    private String anteprimaJson;

    @Column(columnDefinition = "TEXT")
    private String errore;

    @Column(name = "documento_id")
    private Long documentoId;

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
