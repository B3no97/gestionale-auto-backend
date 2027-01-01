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

    /** Semantic evidence check: ambiguous or contradictory provenance remains fail-closed. */
    public boolean proveMargineCoerenti() {
        if (!proveMargineComplete() || trattamento != TrattamentoIva.REGIME_MARGINE || provenienzaAcquisto == null) return false;
        String cedente = normalizza(tipologiaCedente);
        String prova = normalizza(attestazione);
        boolean tipoCoerente = switch (provenienzaAcquisto) {
            case PRIVATO -> cedente.equals("PRIVATO") || cedente.equals("CONSUMATORE") || cedente.equals("PERSONA FISICA");
            case REGIME_MARGINE -> cedente.equals("REGIME MARGINE") || cedente.equals("RIVENDITORE REGIME MARGINE") || cedente.equals("SOGGETTO REGIME MARGINE");
            case FRANCHIGIA_UE -> cedente.equals("FRANCHIGIA UE") || cedente.equals("SOGGETTO FRANCHIGIA UE");
            case IVA_NON_DETRATTA -> cedente.equals("IVA NON DETRATTA") || cedente.equals("SOGGETTO IVA NON DETRATTA");
            case ESENTE_ART_10_27_QUINQUIES -> cedente.equals("ESENTE ART 10 27 QUINQUIES") || cedente.equals("SOGGETTO ESENTE");
            default -> false;
        };
        boolean attestazioneCoerente = switch (provenienzaAcquisto) {
            case PRIVATO -> prova.contains("PRIVAT");
            case REGIME_MARGINE -> prova.contains("MARGIN") || prova.contains("MARGINE");
            case FRANCHIGIA_UE -> prova.contains("FRANCHIG");
            case IVA_NON_DETRATTA -> prova.contains("NON DETRA") || prova.contains("INDETRA");
            case ESENTE_ART_10_27_QUINQUIES -> prova.contains("ESENT") || prova.contains("27 QUINQUIES");
            default -> false;
        };
        return tipoCoerente && attestazioneCoerente;
    }

    private String normalizza(String value) {
        return value == null ? "" : java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "").trim().toUpperCase(java.util.Locale.ROOT)
            .replaceAll("[^A-Z0-9 ]", " ").replaceAll("\\s+", " ");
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
