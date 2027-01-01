package com.example.gestionale_auto.iva.model;
import jakarta.persistence.*; import lombok.Getter; import lombok.NoArgsConstructor; import lombok.Setter;
import java.time.Instant; import java.time.LocalDate;
@Entity @Table(name="iva_prove_pagamento_documento",indexes=@Index(name="idx_iva_prova_pagamento_doc",columnList="documento_id,data_pagamento"))
@Getter @Setter @NoArgsConstructor
public class ProvaPagamentoDocumento {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(name="documento_id",nullable=false) private Long documentoId;
 @Column(name="data_pagamento",nullable=false) private LocalDate dataPagamento;
 @Column(name="riferimento_transazione",nullable=false,length=160) private String riferimentoTransazione;
 @Column(name="sha256_prova",nullable=false,length=64) private String sha256Prova;
 @Column(name="percorso_prova",nullable=false,length=500) private String percorsoProva;
 @Column(name="operatore",nullable=false,length=150) private String operatore;
 @Column(name="creata_il",nullable=false,updatable=false) private Instant creataIl;
 @PrePersist void onCreate(){if(creataIl==null)creataIl=Instant.now();}
}