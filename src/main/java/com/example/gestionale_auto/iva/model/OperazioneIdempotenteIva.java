package com.example.gestionale_auto.iva.model;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.Instant;
@Entity
@Table(name = "iva_operazioni_idempotenti",
    uniqueConstraints = @UniqueConstraint(name = "uk_iva_idempotenza_ambito_chiave", columnNames = {"ambito", "chiave"}))
@Getter @Setter @NoArgsConstructor
public class OperazioneIdempotenteIva {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "ambito", nullable = false, length = 120) private String ambito;
    @Column(name = "chiave", nullable = false, length = 128) private String chiave;
    @Column(name = "hash_richiesta", nullable = false, length = 64) private String hashRichiesta;
    @Column(name = "stato", nullable = false, length = 20) private String stato;
    @Column(name = "tipo_risposta", length = 255) private String tipoRisposta;
    @Column(name = "risposta_json", columnDefinition = "LONGTEXT") private String rispostaJson;
    @Column(name = "creata_il", nullable = false) private Instant creataIl;
    @Column(name = "completata_il") private Instant completataIl;
    @PrePersist void prePersist() { if (creataIl == null) creataIl = Instant.now(); }
}