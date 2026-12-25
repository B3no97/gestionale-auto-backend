package com.example.gestionale_auto.amministrazione.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "admin_documenti_allegati", schema = "gestionale_auto",
       indexes = @Index(name = "idx_admin_allegato_documento", columnList = "documento_id"))
@Getter
@Setter
@NoArgsConstructor
public class AllegatoAmministrativo {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "documento_id", nullable = false)
    private DocumentoAmministrativo documento;

    @Column(name = "nome_originale", nullable = false, length = 255)
    private String nomeOriginale;

    @Column(name = "percorso_storage", nullable = false, length = 500, unique = true)
    private String percorsoStorage;

    @Column(name = "tipo_contenuto", nullable = false, length = 100)
    private String tipoContenuto;

    @Column(name = "dimensione_bytes", nullable = false)
    private long dimensioneBytes;

    @Column(name = "sha256", nullable = false, length = 64)
    private String sha256;

    @Column(nullable = false, updatable = false)
    private Instant caricatoIl;

    @PrePersist
    void onCreate() {
        caricatoIl = Instant.now();
    }
}
