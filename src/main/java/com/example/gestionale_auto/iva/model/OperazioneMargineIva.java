package com.example.gestionale_auto.iva.model;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.model.Auto;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "iva_operazioni_margine", schema = "gestionale_auto",
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_iva_margine_doc_auto_tipo",
               columnNames = {"documento_id", "auto_id", "tipo"}),
           @UniqueConstraint(name = "uk_iva_margine_protocollo", columnNames = {"anno_protocollo", "numero_protocollo"})
       },
       indexes = {
           @Index(name = "idx_iva_margine_data_tipo", columnList = "data_operazione, tipo"),
           @Index(name = "idx_iva_margine_stato", columnList = "stato")
       })
@Getter
@Setter
@NoArgsConstructor
public class OperazioneMargineIva {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "auto_id", nullable = false)
    private Auto auto;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "documento_id", nullable = false)
    private DocumentoAmministrativo documento;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private TipoOperazioneMargineIva tipo;

    @Column(name = "data_operazione", nullable = false)
    private LocalDate dataOperazione;

    @Column(name = "anno_protocollo")
    private Integer annoProtocollo;

    @Column(name = "numero_protocollo")
    private Long numeroProtocollo;

    @Column(name = "importo_lordo", nullable = false, precision = 15, scale = 2)
    private BigDecimal importoLordo;

    @Column(name = "aliquota_iva", precision = 5, scale = 2)
    private BigDecimal aliquotaIva;

    @Column(name = "riferimento_riga", length = 120)
    private String riferimentoRiga;

    @Column(length = 1000)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatoOperazioneMargineIva stato = StatoOperazioneMargineIva.DA_VERIFICARE;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_margine_snapshot", length = 20)
    private MetodoMargine metodoMargineSnapshot;

    @Column(name = "riferimento_normativo", length = 100)
    private String riferimentoNormativo;

    @Column(name = "creata_da", nullable = false, length = 150)
    private String creataDa;

    @Column(name = "validata_da", length = 150)
    private String validataDa;

    @Column(name = "validata_il")
    private Instant validataIl;

    @Column(name = "creata_il", nullable = false, updatable = false)
    private Instant creataIl;

    @Column(name = "modificata_il", nullable = false)
    private Instant modificataIl;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        creataIl = now;
        modificataIl = now;
    }

    @PreUpdate
    void onUpdate() {
        modificataIl = Instant.now();
    }
}
