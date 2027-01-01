package com.example.gestionale_auto.iva.model;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.model.Auto;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "iva_regimi_veicoli", 
       indexes = @Index(name = "idx_iva_veicolo_trattamento", columnList = "trattamento"))
@Getter
@Setter
@NoArgsConstructor
public class RegimeIvaVeicolo {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "auto_id", nullable = false, unique = true)
    private Auto auto;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "documento_acquisto_id")
    private DocumentoAmministrativo documentoAcquisto;

    @Enumerated(EnumType.STRING)
    @Column(name = "provenienza_acquisto", nullable = false, length = 24)
    private ProvenienzaAcquisto provenienzaAcquisto = ProvenienzaAcquisto.DA_VERIFICARE;

    @Enumerated(EnumType.STRING)
    @Column(name = "trattamento", nullable = false, length = 24)
    private TrattamentoIva trattamento = TrattamentoIva.DA_VERIFICARE;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_margine", nullable = false, length = 20)
    private MetodoMargine metodoMargine = MetodoMargine.DA_VERIFICARE;

    @Enumerated(EnumType.STRING)
    @Column(name = "stato_verifica", nullable = false, length = 20)
    private StatoVerificaIva statoVerifica = StatoVerificaIva.DA_VERIFICARE;

    @Column(name = "riferimento_documentale", length = 255)
    private String riferimentoDocumentale;

    @Column(name = "identita_veicolo_verificata", nullable = false)
    private boolean identitaVeicoloVerificata;

    @Column(name = "provenienza_verificata", nullable = false)
    private boolean provenienzaVerificata;

    @Column(name = "mancata_detraibilita_documentata", nullable = false)
    private boolean mancataDetraibilitaDocumentata;

    @Column(name = "tipologia_cedente", length = 50)
    private String tipologiaCedente;

    @Column(name = "riferimento_prova", length = 500)
    private String riferimentoProva;

    @Column(name = "attestazione", length = 1000)
    private String attestazione;

    @Column(name = "note_verifica", columnDefinition = "TEXT")
    private String noteVerifica;

    @Column(name = "validato_il")
    private Instant validatoIl;

    @Column(name = "creato_il", nullable = false, updatable = false)
    private Instant creatoIl;

    @Column(name = "modificato_il", nullable = false)
    private Instant modificatoIl;

    public boolean proveMargineComplete() {
        return identitaVeicoloVerificata && provenienzaVerificata && mancataDetraibilitaDocumentata
            && tipologiaCedente != null && !tipologiaCedente.isBlank()
            && riferimentoProva != null && !riferimentoProva.isBlank()
            && attestazione != null && !attestazione.isBlank();
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        creatoIl = now;
        modificatoIl = now;
    }

    @PreUpdate
    void onUpdate() {
        modificatoIl = Instant.now();
    }
}
