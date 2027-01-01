package com.example.gestionale_auto.amministrazione.model;

import jakarta.persistence.*;
import lombok.Getter; import lombok.NoArgsConstructor; import lombok.Setter;
import java.time.Instant;

@Entity @Table(name="importazioni_zip_batch")
@Getter @Setter @NoArgsConstructor
public class ImportazioneZipBatch {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(name="hash_archivio",nullable=false,length=64,unique=true) private String hashArchivio;
 @Column(name="nome_originale",nullable=false,length=255) private String nomeOriginale;
 @Column(name="dimensione_bytes",nullable=false) private long dimensioneBytes;
 @Column(name="percorso_archivio",nullable=false,length=500) private String percorsoArchivio;
 @Column(nullable=false,length=24) private String stato;
 @Column(name="totale_voci",nullable=false) private int totaleVoci;
 @Column(name="voci_completate",nullable=false) private int vociCompletate;
 @Column(name="voci_errore",nullable=false) private int vociErrore;
 @Column(name="voci_ignorate",nullable=false) private int vociIgnorate;
 @Column(name="lease_token",length=36) private String leaseToken;
 @Column(name="lease_scade_il") private Instant leaseScadeIl;
 @Column(name="ultimo_errore",columnDefinition="TEXT") private String ultimoErrore;
 @Column(name="creato_da",nullable=false,length=150) private String creatoDa;
 @Column(name="creata_il",nullable=false,updatable=false) private Instant creataIl;
 @Column(name="modificata_il",nullable=false) private Instant modificataIl;
 @Version private Long versione;
 @PrePersist void onCreate(){Instant now=Instant.now();creataIl=now;modificataIl=now;}
 @PreUpdate void onUpdate(){modificataIl=Instant.now();}
}