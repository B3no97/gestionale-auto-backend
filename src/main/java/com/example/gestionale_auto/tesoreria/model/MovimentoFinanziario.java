package com.example.gestionale_auto.tesoreria.model;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "tesoreria_movimenti_finanziari", schema = "gestionale_auto",
    uniqueConstraints = @UniqueConstraint(name = "uk_tesoreria_movimento_idempotenza", columnNames = "chiave_idempotenza"),
    indexes = {@Index(name = "idx_tesoreria_movimento_data", columnList = "data_movimento, stato"),
        @Index(name = "idx_tesoreria_movimento_anagrafica", columnList = "anagrafica_id")})
@Getter @Setter @NoArgsConstructor
public class MovimentoFinanziario {
    public enum Tipo { INCASSO, PAGAMENTO }
    public enum Stato { REGISTRATO, ANNULLATO }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "anagrafica_id", nullable = false) private AnagraficaAmministrativa anagrafica;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16) private Tipo tipo;
    @Column(name = "data_movimento", nullable = false) private LocalDate dataMovimento;
    @Column(nullable = false, precision = 15, scale = 2) private BigDecimal importo;
    @Column(nullable = false, length = 3) private String valuta = "EUR";
    @Column(length = 160) private String riferimento;
    @Column(name = "chiave_idempotenza", nullable = false, length = 100) private String chiaveIdempotenza;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16) private Stato stato = Stato.REGISTRATO;
    @Version private long versione;
    @Column(name = "creato_il", nullable = false, updatable = false) private Instant creatoIl;
    @PrePersist void creaTimestamp() { creatoIl = Instant.now(); }
}
