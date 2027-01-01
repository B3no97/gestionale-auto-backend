package com.example.gestionale_auto.amministrazione.model;

import jakarta.persistence.*;
import lombok.Getter; import lombok.NoArgsConstructor; import lombok.Setter;
import java.time.Instant;

@Entity @Table(name="importazioni_zip_orphan_scan")
@Getter @Setter @NoArgsConstructor
public class ImportazioneZipOrphanScan {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(nullable=false,length=150) private String operatore;
 @Column(name="creata_il",nullable=false,updatable=false) private Instant creataIl;
 @Column(name="oggetti_scansionati",nullable=false) private int oggettiScansionati;
 @Column(name="riferimenti_db",nullable=false) private int riferimentiDb;
 @Column(name="candidati_orfani",nullable=false) private int candidatiOrfani;
 @Column(name="report_sha256",nullable=false,length=64) private String reportSha256;
 @Lob @Column(name="report_json",nullable=false,columnDefinition="LONGTEXT") private String reportJson;
 @PrePersist void onCreate(){if(creataIl==null)creataIl=Instant.now();}
}