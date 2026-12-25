package com.example.gestionale_auto.amministrazione.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "admin_documenti", schema = "gestionale_auto",
       indexes = {
           @Index(name = "idx_admin_documento_data", columnList = "data_documento"),
           @Index(name = "idx_admin_documento_tipo", columnList = "tipo"),
           @Index(name = "idx_admin_documento_anagrafica", columnList = "anagrafica_id")
       })
@Getter
@Setter
@NoArgsConstructor
public class DocumentoAmministrativo {
    public enum Tipo {
        FATTURA_ACQUISTO, FATTURA_VENDITA, NOTA_CREDITO, NOTA_DEBITO,
        ATTO_ACQUISTO, ATTO_VENDITA, RICEVUTA, SPESE, ALTRO
    }
    public enum Stato { BOZZA, REGISTRATO, ARCHIVIATO }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Tipo tipo;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Stato stato = Stato.BOZZA;

    @Size(max = 80)
    @Column(name = "numero_documento", length = 80)
    private String numeroDocumento;

    @NotNull
    @Column(name = "data_documento", nullable = false)
    private LocalDate dataDocumento;

    @Column(name = "data_scadenza")
    private LocalDate dataScadenza;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "anagrafica_id")
    private AnagraficaAmministrativa anagrafica;

    @Column(name = "imponibile", precision = 15, scale = 2)
    private BigDecimal imponibile;

    @Column(name = "imposta", precision = 15, scale = 2)
    private BigDecimal imposta;

    @Column(name = "totale", precision = 15, scale = 2)
    private BigDecimal totale;

    /**
     * Impronta univoca per prevenire l'importazione ripetuta dello stesso documento.
     * Per FatturaPA è derivata dai dati identificativi dell'emittente e della fattura;
     * per gli atti PDF dall'hash SHA-256 del file originale.
     */
    @Column(name = "impronta_documento", length = 64, unique = true)
    private String improntaDocumento;

    @Size(max = 3)
    @Column(nullable = false, length = 3)
    private String valuta = "EUR";

    @Column(columnDefinition = "TEXT")
    private String descrizione;

    /** Snapshot JSON dei dati strutturati estratti dal file originale (righe, IVA, pagamenti, veicolo, testo OCR). */
    @JsonIgnore
    @Lob
    @Column(name = "dati_estratti")
    private String datiEstratti;

    @Column(nullable = false, updatable = false)
    private Instant creatoIl;

    @Column(nullable = false)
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
