package com.example.gestionale_auto.iva.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Valutazione deterministica e conservativa dell'eleggibilità alla lavorazione massiva.
 * Non valida registrazioni IVA e non sostituisce la decisione tributaria dell'operatore.
 */
public final class ValutazioneEleggibilitaIva {
    public enum Motivo {
        QUADRATURA, SNAPSHOT_STALE, DIREZIONE, TIPO_DOCUMENTO, VEICOLO,
        PROVENIENZA, DETRAIBILITA, REVERSE_CHARGE, NOTE_CREDITO_DEBITO,
        PERMUTA, ACCONTO, UE_EXTRAUE, PERIODO_CHIUSO, DUPLICATO, METODO_MARGINE_NON_CONFERMATO,
        REGOLA_ASSENTE, REGOLA_CONFLITTO, NATURA_NON_COHERENTE, ESIGIBILITA, NON_N5_REVISIONE_MANUALE
    }

    public record Riga(
        String natura, BigDecimal aliquota, BigDecimal imponibile, BigDecimal imposta,
        String esigibilita, boolean reverseCharge, boolean notaNonRiconciliata,
        int regoleApprovateCorrispondenti, boolean classificazioneConfermata,
        boolean detraibilitaEsplicita, String trattamentoRegolaApprovata
    ) {}

    public record Documento(
        int versioneParserSnapshot, int versioneParserCorrente, boolean quadraturaOk,
        String direzione, String tipoDocumentoXml, boolean periodoChiuso, boolean duplicato,
        boolean veicoloCollegato, boolean veicoloEsistente, boolean provenienzaVerificata,
        boolean mancataDetrazioneDocumentata, String riferimentoProva,
        boolean permuta, boolean acconto, boolean operazioneEstera,
        boolean metodoMargineGlobaleConfermato, List<Riga> righe
    ) {}

    public record PropostaRiga(
        int numeroRiga, String trattamentoProposto, String certezza,
        String motivazione, List<Motivo> eccezioni
    ) {}

    public record Esito(
        boolean eleggibileMassiva, String stato, List<Motivo> eccezioni,
        List<PropostaRiga> righe
    ) {}

    private ValutazioneEleggibilitaIva() {}

    public static Esito valuta(Documento documento) {
        Objects.requireNonNull(documento, "documento");
        List<Motivo> blockers = new ArrayList<>();
        if (documento.versioneParserSnapshot() != documento.versioneParserCorrente()) blockers.add(Motivo.SNAPSHOT_STALE);
        if (!documento.quadraturaOk()) blockers.add(Motivo.QUADRATURA);
        if (!"ACQUISTO".equals(documento.direzione()) && !"VENDITA".equals(documento.direzione())) blockers.add(Motivo.DIREZIONE);
        if (documento.periodoChiuso()) blockers.add(Motivo.PERIODO_CHIUSO);
        if (documento.duplicato()) blockers.add(Motivo.DUPLICATO);
        if (documento.permuta()) blockers.add(Motivo.PERMUTA);
        if (documento.acconto()) blockers.add(Motivo.ACCONTO);
        if (documento.operazioneEstera()) blockers.add(Motivo.UE_EXTRAUE);
        if (documento.righe() == null || documento.righe().isEmpty()) blockers.add(Motivo.QUADRATURA);

        boolean fatturaSupportata = List.of("TD01", "TD24", "TD25").contains(
            Objects.toString(documento.tipoDocumentoXml(), "").toUpperCase(Locale.ROOT));
        if (!fatturaSupportata) blockers.add(Motivo.TIPO_DOCUMENTO);

        boolean n5Only = documento.righe() != null && !documento.righe().isEmpty()
            && documento.righe().stream().allMatch(r -> r != null
                && "N5".equalsIgnoreCase(Objects.toString(r.natura(), "").trim()));
        if (documento.righe() != null && documento.righe().stream().anyMatch(Objects::isNull)) blockers.add(Motivo.QUADRATURA);
        if (!n5Only && documento.righe() != null && documento.righe().stream()
                .anyMatch(r -> r == null || !"N5".equalsIgnoreCase(Objects.toString(r.natura(), "").trim()))) {
            blockers.add(Motivo.NON_N5_REVISIONE_MANUALE);
        }
        if (n5Only && !documento.metodoMargineGlobaleConfermato()) blockers.add(Motivo.METODO_MARGINE_NON_CONFERMATO);
        boolean veicoloProvenienza = documento.veicoloCollegato() && documento.veicoloEsistente()
            && documento.provenienzaVerificata() && documento.mancataDetrazioneDocumentata()
            && documento.riferimentoProva() != null && !documento.riferimentoProva().isBlank();
        if (n5Only && !veicoloProvenienza) {
            if (!documento.veicoloCollegato() || !documento.veicoloEsistente()) blockers.add(Motivo.VEICOLO);
            if (!documento.provenienzaVerificata() || !documento.mancataDetrazioneDocumentata()
                    || documento.riferimentoProva() == null || documento.riferimentoProva().isBlank()) blockers.add(Motivo.PROVENIENZA);
        }

        List<PropostaRiga> proposals = new ArrayList<>();
        boolean allRowsEligible = documento.righe() != null && !documento.righe().isEmpty();
        int index = 0;
        for (Riga row : documento.righe() == null ? List.<Riga>of() : documento.righe()) {
            index++;
            List<Motivo> rowBlockers = new ArrayList<>();
            if (row == null) {
                allRowsEligible = false;
                proposals.add(new PropostaRiga(index, "DA_VERIFICARE", "DA_DECIDERE",
                    "Riga IVA nulla o non leggibile: ricostruire il dato originale.", List.of(Motivo.QUADRATURA)));
                continue;
            }
            String nature = Objects.toString(row.natura(), "").trim().toUpperCase(Locale.ROOT);
            String treatment = "DA_VERIFICARE";
            String confidence = "DA_DECIDERE";
            String reason = "La classificazione fiscale richiede valutazione umana o regola approvata.";
            if (row.reverseCharge() || nature.startsWith("N6")) rowBlockers.add(Motivo.REVERSE_CHARGE);
            if (nature.startsWith("N3")) rowBlockers.add(Motivo.NATURA_NON_COHERENTE);
            if (row.notaNonRiconciliata()) rowBlockers.add(Motivo.NOTE_CREDITO_DEBITO);
            if (row.imponibile() == null || row.imposta() == null) rowBlockers.add(Motivo.QUADRATURA);
            if ("D".equalsIgnoreCase(row.esigibilita()) || "S".equalsIgnoreCase(row.esigibilita())
                    || (row.esigibilita() != null && !row.esigibilita().isBlank() && !"I".equalsIgnoreCase(row.esigibilita()))) {
                rowBlockers.add(Motivo.ESIGIBILITA);
            }
            if (nature.equals("N5")) {
                treatment = "REGIME_MARGINE";
                confidence = "PROPOSTA_CONDIZIONATA";
                reason = "N5 è un segnale, non prova del regime: servono veicolo, provenienza e mancata detrazione a monte documentati.";
                if (row.imposta() == null || row.imposta().compareTo(BigDecimal.ZERO) != 0) rowBlockers.add(Motivo.NATURA_NON_COHERENTE);
                if (row.esigibilita() != null && !row.esigibilita().isBlank() && !"I".equalsIgnoreCase(row.esigibilita())) rowBlockers.add(Motivo.ESIGIBILITA);
                if (!veicoloProvenienza) {
                    if (!documento.veicoloCollegato() || !documento.veicoloEsistente()) rowBlockers.add(Motivo.VEICOLO);
                    if (!documento.provenienzaVerificata() || !documento.mancataDetrazioneDocumentata()
                            || documento.riferimentoProva() == null || documento.riferimentoProva().isBlank()) rowBlockers.add(Motivo.PROVENIENZA);
                } else if (documento.metodoMargineGlobaleConfermato()) {
                    confidence = "DETERMINISTICO_DOCUMENTALE";
                    reason = "N5 coerente con metodo globale confermato, veicolo esistente e prove documentali registrate; la validazione resta un'azione separata.";
                } else {
                    rowBlockers.add(Motivo.METODO_MARGINE_NON_CONFERMATO);
                    reason = "Il metodo globale non è confermato/valido alla data del documento: serve verifica della configurazione fiscale.";
                }
            } else {
                int matches = row.regoleApprovateCorrispondenti();
                if (matches == 0) rowBlockers.add(Motivo.REGOLA_ASSENTE);
                if (matches > 1) rowBlockers.add(Motivo.REGOLA_CONFLITTO);
                if (matches == 1 && row.classificazioneConfermata() && row.detraibilitaEsplicita()
                        && row.trattamentoRegolaApprovata() != null && !row.trattamentoRegolaApprovata().isBlank()
                        && rowBlockers.isEmpty()) {
                    treatment = row.trattamentoRegolaApprovata();
                    confidence = "DETERMINISTICO_DOCUMENTALE";
                    reason = "Unica regola approvata applicabile e classificazione/detraibilità esplicitamente confermate.";
                } else {
                    reason = "Nature e aliquote diverse da N5 richiedono scelta esplicita e regola approvata; detraibilità mai inferita.";
                }
            }
            if (!row.detraibilitaEsplicita() && !"N5".equals(nature)) rowBlockers.add(Motivo.DETRAIBILITA);
            boolean rowEligible = rowBlockers.isEmpty() && (nature.equals("N5") ? veicoloProvenienza && documento.metodoMargineGlobaleConfermato()
                : row.regoleApprovateCorrispondenti() == 1 && row.classificazioneConfermata()
                    && row.detraibilitaEsplicita() && row.trattamentoRegolaApprovata() != null
                    && !row.trattamentoRegolaApprovata().isBlank());
            if (!rowEligible) allRowsEligible = false;
            proposals.add(new PropostaRiga(index, treatment, confidence, reason, List.copyOf(rowBlockers)));
            blockers.addAll(rowBlockers);
        }

        boolean eligible = blockers.isEmpty() && allRowsEligible && fatturaSupportata && n5Only;
        return new Esito(eligible, eligible ? (n5Only ? "ELEGIBILE_N5_CON_PROVE" : "ELEGIBILE_REGOLA_APPROVATA") : "ECCEZIONE_UMANA",
            List.copyOf(blockers.stream().distinct().toList()), List.copyOf(proposals));
    }
}
