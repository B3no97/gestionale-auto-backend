package com.example.gestionale_auto.amministrazione.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.Instant;

@Entity
@Table(name = "audit_archiviazione_documenti", schema = "gestionale_auto", indexes = @Index(name = "idx_audit_arch_doc_documento", columnList = "documento_id"))
@Getter @Setter @NoArgsConstructor
public class AuditArchiviazioneDocumento {
 @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
 @Column(name="documento_id", nullable=false) private Long documentoId;
 @Column(name="batch_id", nullable=false, length=36) private String batchId;
 @Column(name="azione", nullable=false, length=24) private String azione;
 @Column(name="motivo", nullable=false, length=1000) private String motivo;
 @Column(name="utente", nullable=false, length=120) private String utente;
 @Lob @Column(name="snapshot_prima", columnDefinition="LONGTEXT") private String snapshotPrima;
 @Column(name="creato_il", nullable=false, updatable=false) private Instant creatoIl;
 @PrePersist void onCreate(){ creatoIl=Instant.now(); }
}
