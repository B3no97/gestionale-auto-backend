package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "iva_regole_classificazione", schema = "gestionale_auto",
    indexes = {@Index(name = "idx_iva_regole_stato_priorita", columnList = "stato,priorita"),
               @Index(name = "idx_iva_regole_codice_versione", columnList = "codice_regola,versione")})
@Getter @Setter @NoArgsConstructor
public class RegolaClassificazioneIva {
    public enum Stato { BOZZA, APPROVATA, ATTIVA, DISATTIVATA }
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name="codice_regola", nullable=false, length=36) private String codiceRegola;
    @Column(nullable=false) private Integer versione;
    @Column(nullable=false, length=120) private String nome;
    @Enumerated(EnumType.STRING) @Column(nullable=false, length=16) private Stato stato = Stato.BOZZA;
    @Column(name="valida_dal") private LocalDate validaDal;
    @Column(name="valida_al") private LocalDate validaAl;
    @Column(name="piva_fornitore", length=16) private String pivaFornitore;
    @Column(length=12) private String direzione;
    @Column(name="tipo_documento", length=8) private String tipoDocumento;
    @Column(length=8) private String natura;
    @Column(precision=7, scale=3) private java.math.BigDecimal aliquota;
    @Column(name="descrizione_contiene", length=160) private String descrizioneContiene;
    @Column(name="veicolo_id") private Long veicoloId;
    @Column(nullable=false, length=32) private String trattamento;
    @Column(nullable=false, length=48) private String classificazione;
    @Column(name="percentuale_detraibilita", precision=7, scale=3) private java.math.BigDecimal percentualeDetraibilita;
    @Column(nullable=false) private Integer priorita = 100;
    @Column(name="approvata_da", length=120) private String approvataDa;
    @Column(name="approvata_il") private Instant approvataIl;
    @Column(name="creata_da", nullable=false, length=120) private String creataDa;
    @Column(name="creata_il", nullable=false) private Instant creataIl;
    @Column(name="modificata_il", nullable=false) private Instant modificataIl;
    @Column(name="audit_json", columnDefinition="TEXT") private String auditJson;
    @PrePersist void create(){ Instant now=Instant.now(); if(creataIl==null) creataIl=now; modificataIl=now; }
    @PreUpdate void update(){ modificataIl=Instant.now(); }
}
