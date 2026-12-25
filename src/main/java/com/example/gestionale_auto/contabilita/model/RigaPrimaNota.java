package com.example.gestionale_auto.contabilita.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "prima_nota_righe", schema = "gestionale_auto",
       indexes = @Index(name = "idx_prima_nota_riga_testata", columnList = "prima_nota_id"))
@Getter
@Setter
@NoArgsConstructor
public class RigaPrimaNota {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "prima_nota_id", nullable = false)
    private PrimaNota primaNota;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conto_id", nullable = false)
    private ContoContabile conto;

    @Column(name = "numero_riga", nullable = false)
    private Integer numeroRiga;

    @Column(length = 300)
    private String descrizione;

    @Column(precision = 15, scale = 2)
    private BigDecimal dare;

    @Column(precision = 15, scale = 2)
    private BigDecimal avere;
}
