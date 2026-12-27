package com.example.gestionale_auto.tesoreria.model;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "tesoreria_partite", schema = "gestionale_auto",
    uniqueConstraints = @UniqueConstraint(name = "uk_tesoreria_partita_documento_rata", columnNames = {"documento_id", "numero_rata"}),
    indexes = {@Index(name = "idx_tesoreria_partita_scadenza", columnList = "data_scadenza, stato"),
        @Index(name = "idx_tesoreria_partita_anagrafica", columnList = "anagrafica_id, stato")})
@Getter @Setter @NoArgsConstructor
public class PartitaContabile {
    public enum Tipo { CLIENTE, FORNITORE }
    public enum Stato { APERTA, PARZIALE, CHIUSA, ANNULLATA }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "documento_id", nullable = false) private DocumentoAmministrativo documento;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "anagrafica_id", nullable = false) private AnagraficaAmministrativa anagrafica;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16) private Tipo tipo;
    @Column(name = "numero_rata", nullable = false) private int numeroRata = 1;
    @Column(name = "data_scadenza") private LocalDate dataScadenza;
    @Column(name = "importo_originario", nullable = false, precision = 15, scale = 2) private BigDecimal importoOriginario;
    @Column(nullable = false, length = 3) private String valuta = "EUR";
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16) private Stato stato = Stato.APERTA;
    @Version private long versione;
    @Column(name = "creato_il", nullable = false, updatable = false) private Instant creatoIl;
    @Column(name = "modificato_il", nullable = false) private Instant modificatoIl;
    @PrePersist void creaTimestamp() { Instant now = Instant.now(); creatoIl = now; modificatoIl = now; }
    @PreUpdate void aggiornaTimestamp() { modificatoIl = Instant.now(); }
}
