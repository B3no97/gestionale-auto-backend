package com.example.gestionale_auto.amministrazione.model;

import jakarta.persistence.*;
import lombok.Getter; import lombok.NoArgsConstructor; import lombok.Setter;
import java.time.Instant;

@Entity @Table(name="importazioni_zip_batch_voci",uniqueConstraints=@UniqueConstraint(name="uk_importazioni_zip_batch_percorso",columnNames={"batch_id","percorso_entry"}))
@Getter @Setter @NoArgsConstructor
public class ImportazioneZipBatchVoce {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="batch_id",nullable=false) private ImportazioneZipBatch batch;
 @Column(name="percorso_entry",nullable=false,length=500) private String percorsoEntry;
 @Column(name="nome_originale",nullable=false,length=255) private String nomeOriginale;
 @Column(name="sha256_entry",length=64) private String sha256Entry;
 @Column(nullable=false,length=24) private String stato;
 @Column(name="importazione_id") private Long importazioneId;
 @Column(columnDefinition="TEXT") private String errore;
 @Column(nullable=false) private int tentativi;
 @Column(name="creata_il",nullable=false,updatable=false) private Instant creataIl;
 @Column(name="modificata_il",nullable=false) private Instant modificataIl;
 @Version private Long versione;
 @PrePersist void onCreate(){Instant now=Instant.now();creataIl=now;modificataIl=now;}
 @PreUpdate void onUpdate(){modificataIl=Instant.now();}
}