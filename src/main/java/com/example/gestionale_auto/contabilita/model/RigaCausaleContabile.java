package com.example.gestionale_auto.contabilita.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "causali_contabili_righe", schema = "gestionale_auto",
       uniqueConstraints = @UniqueConstraint(name = "uk_causale_numero_riga", columnNames = {"causale_id", "numero_riga"}),
       indexes = @Index(name = "idx_causale_riga_conto", columnList = "conto_id"))
@Getter
@Setter
@NoArgsConstructor
public class RigaCausaleContabile {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "causale_id", nullable = false)
    private CausaleContabile causale;

    @Column(name = "numero_riga", nullable = false)
    private Integer numeroRiga;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conto_id", nullable = false)
    private ContoContabile conto;

    @Enumerated(EnumType.STRING)
    @Column(name = "fonte_importo", nullable = false, length = 40)
    private FonteImportoContabile fonteImporto;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private VersoContabile verso;

    @Column(nullable = false, length = 160)
    private String descrizione;

    @Column(name = "associa_anagrafica_documento", nullable = false)
    private boolean associaAnagraficaDocumento;
}
