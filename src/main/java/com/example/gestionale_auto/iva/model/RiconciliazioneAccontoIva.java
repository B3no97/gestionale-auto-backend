package com.example.gestionale_auto.iva.model;
import jakarta.persistence.*; import lombok.Getter; import lombok.NoArgsConstructor; import lombok.Setter;
import java.math.BigDecimal; import java.time.Instant;
@Entity @Table(name="iva_riconciliazioni_acconti",uniqueConstraints={@UniqueConstraint(name="uk_iva_acconto_riga_finale",columnNames={"riga_acconto_id","riga_finale_id"}),@UniqueConstraint(name="uk_iva_acconto_hash",columnNames="hash_operazione")},indexes={@Index(name="idx_iva_acconto_veicolo",columnList="veicolo_id"),@Index(name="idx_iva_acconto_finale",columnList="riga_finale_id")})
@Getter @Setter @NoArgsConstructor
public class RiconciliazioneAccontoIva {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(name="riga_acconto_id",nullable=false) private Long rigaAccontoId;
 @Column(name="riga_finale_id",nullable=false) private Long rigaFinaleId;
 @Column(name="veicolo_id",nullable=false) private Long veicoloId;
 @Column(name="imponibile_allocato",nullable=false,precision=15,scale=2) private BigDecimal imponibileAllocato;
 @Column(name="imposta_allocata",nullable=false,precision=15,scale=2) private BigDecimal impostaAllocata;
 @Column(name="hash_operazione",nullable=false,length=64) private String hashOperazione;
 @Column(name="creata_da",nullable=false,length=150) private String creataDa;
 @Column(name="creata_il",nullable=false,updatable=false) private Instant creataIl;
 @PrePersist void onCreate(){if(creataIl==null)creataIl=Instant.now();}
}