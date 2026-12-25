package com.example.gestionale_auto.contabilita.model;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "prima_nota_righe", schema = "gestionale_auto",
       indexes = {
           @Index(name = "idx_prima_nota_riga_testata", columnList = "prima_nota_id"),
           @Index(name = "idx_prima_nota_riga_anagrafica", columnList = "anagrafica_id")
       })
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

    @Column(name = "conto_codice_snapshot", nullable = false, length = 20)
    private String contoCodiceSnapshot;

    @Column(name = "conto_descrizione_snapshot", nullable = false, length = 160)
    private String contoDescrizioneSnapshot;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "anagrafica_id")
    private AnagraficaAmministrativa anagrafica;

    @Column(name = "numero_riga", nullable = false)
    private Integer numeroRiga;

    @Column(length = 300)
    private String descrizione;

    @Column(precision = 15, scale = 2)
    private BigDecimal dare;

    @Column(precision = 15, scale = 2)
    private BigDecimal avere;
}
