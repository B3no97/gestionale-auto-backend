package com.example.gestionale_auto.iva.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "iva_registrazioni_righe", schema = "gestionale_auto",
       indexes = @Index(name = "idx_iva_riga_registrazione", columnList = "registrazione_id"))
@Getter
@Setter
@NoArgsConstructor
public class RigaRegistrazioneIva {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "registrazione_id", nullable = false)
    private RegistrazioneIva registrazione;

    @Column(name = "numero_riga", nullable = false)
    private Integer numeroRiga;

    @Column(name = "aliquota_iva", precision = 7, scale = 4)
    private BigDecimal aliquotaIva;

    @Column(length = 4)
    private String natura;

    @Column(precision = 15, scale = 2)
    private BigDecimal imponibile;

    @Column(precision = 15, scale = 2)
    private BigDecimal imposta;

    @Column(name = "esigibilita_iva", length = 1)
    private String esigibilitaIva;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private TrattamentoRigaIva trattamento = TrattamentoRigaIva.DA_VERIFICARE;

    @Column(name = "percentuale_detraibilita", precision = 5, scale = 2)
    private BigDecimal percentualeDetraibilita;

    @Column(name = "riferimento_normativo", length = 1000)
    private String riferimentoNormativo;

    @Column(name = "dati_originali", columnDefinition = "TEXT")
    private String datiOriginali;
}
