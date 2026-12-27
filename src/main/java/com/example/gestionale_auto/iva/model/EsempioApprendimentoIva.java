package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name="iva_esempi_apprendimento",
    uniqueConstraints={@UniqueConstraint(name="uk_iva_appr_doc_rev_riga", columnNames={"documento_id","versione_revisione","numero_riga"}), @UniqueConstraint(name="uk_iva_appr_fingerprint", columnNames={"fingerprint"})},
    indexes={
        @Index(name="idx_iva_appr_pattern", columnList="pattern_key"),
        @Index(name="idx_iva_appr_fornitore", columnList="piva_fornitore,tipo_documento,natura"),
        @Index(name="idx_iva_appr_identita", columnList="piva_fornitore,tipo_documento,numero_documento,data_documento,numero_riga"),
        @Index(name="idx_iva_appr_data", columnList="confermato_il")
    })
@Getter @Setter @NoArgsConstructor
public class EsempioApprendimentoIva {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="documento_id",nullable=false) private Long documentoId;
    @Column(name="versione_revisione",nullable=false) private Integer versioneRevisione;
    @Column(name="numero_riga",nullable=false) private Integer numeroRiga;
    @Column(name="versione_esempio",nullable=false) private Integer versioneEsempio;
    @Column(name="fingerprint",nullable=false,length=64) private String fingerprint;
    @Column(name="snapshot_hash",nullable=false,length=64) private String snapshotHash;
    @Column(name="pattern_key",nullable=false,length=64) private String patternKey;
    @Column(name="piva_fornitore",length=16) private String pivaFornitore;
    @Column(name="numero_documento",length=80) private String numeroDocumento;
    @Column(name="data_documento") private LocalDate dataDocumento;
    @Column(name="direzione",length=12) private String direzione;
    @Column(name="tipo_documento",length=8) private String tipoDocumento;
    @Column(name="natura",length=8) private String natura;
    @Column(name="aliquota",precision=7,scale=3) private BigDecimal aliquota;
    @Column(name="descrizione_normalizzata",columnDefinition="TEXT") private String descrizioneNormalizzata;
    @Column(name="parole_chiave",columnDefinition="TEXT") private String paroleChiave;
    @Column(name="targa",length=16) private String targa;
    @Column(name="vin",length=32) private String vin;
    @Column(name="veicolo_id") private Long veicoloId;
    @Column(name="regime_veicolo",length=32) private String regimeVeicolo;
    @Column(name="intestatario_pratica",length=24) private String intestatarioPratica;
    @Column(name="categoria",length=64) private String categoria;
    @Column(name="trattamento",nullable=false,length=32) private String trattamento;
    @Column(name="classificazione",nullable=false,length=48) private String classificazione;
    @Column(name="detraibilita",precision=7,scale=3) private BigDecimal detraibilita;
    @Column(name="motivazione",columnDefinition="TEXT") private String motivazione;
    @Column(name="confidenza",nullable=false,precision=5,scale=4) private BigDecimal confidenza;
    @Column(name="revisore",nullable=false,length=120) private String revisore;
    @Column(name="confermato_il",nullable=false) private Instant confermatoIl;
    @Column(name="feature_json",columnDefinition="LONGTEXT") private String featureJson;
}
