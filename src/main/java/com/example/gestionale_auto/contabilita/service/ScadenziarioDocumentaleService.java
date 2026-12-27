package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.dto.ScadenzaDocumentaleResponse;
import com.example.gestionale_auto.contabilita.model.PrimaNota;
import com.example.gestionale_auto.contabilita.model.StatoPrimaNota;
import com.example.gestionale_auto.contabilita.model.TipoPartitarioConto;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Espone soltanto fatti già persistiti: scadenza del documento e scrittura direttamente collegata.
 * Non deduce incassi, pagamenti, partite o residui da date/importi delle fatture.
 */
@Service
@RequiredArgsConstructor
public class ScadenziarioDocumentaleService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final String NOTA = "Residuo non determinabile: VECTO non dispone ancora di partite aperte e movimenti di incasso/pagamento riconciliati. Le righe Dare/Avere mostrate provengono esclusivamente dalla scrittura collegata al documento.";

    private final DocumentoAmministrativoRepository documenti;
    private final PrimaNotaRepository primeNote;

    @Transactional(readOnly = true)
    public List<ScadenzaDocumentaleResponse> elenco() {
        Map<Long, PrimaNota> scritturePerDocumento = new HashMap<>();
        for (PrimaNota primaNota : primeNote.findAllByOrderByDataRegistrazioneDescIdDesc()) {
            if (primaNota.getDocumento() == null
                    || (primaNota.getStato() != StatoPrimaNota.CONTABILIZZATA && primaNota.getStato() != StatoPrimaNota.STORNATA)) continue;
            scritturePerDocumento.putIfAbsent(primaNota.getDocumento().getId(), primaNota);
        }

        List<ScadenzaDocumentaleResponse> righe = new ArrayList<>();
        for (DocumentoAmministrativo documento : documenti.findAllByOrderByDataDocumentoDescIdDesc()) {\n            if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) continue;
            PrimaNota primaNota = scritturePerDocumento.get(documento.getId());
            BigDecimal dare = ZERO;
            BigDecimal avere = ZERO;
            if (primaNota != null && (primaNota.getStato() == StatoPrimaNota.CONTABILIZZATA || primaNota.getStato() == StatoPrimaNota.STORNATA)) {
                for (var riga : primaNota.getRighe()) {
                    var conto = riga.getConto();
                    if (conto != null && conto.getTipoPartitario() != TipoPartitarioConto.NESSUNO
                            && documento.getAnagrafica() != null && riga.getAnagrafica() != null
                            && documento.getAnagrafica().getId().equals(riga.getAnagrafica().getId())) {
                        dare = dare.add(nvl(riga.getDare()));
                        avere = avere.add(nvl(riga.getAvere()));
                    }
                }
            }
            righe.add(new ScadenzaDocumentaleResponse(
                documento.getId(), documento.getNumeroDocumento(), documento.getTipo(), documento.getStato(),
                documento.getDataDocumento(), documento.getDataScadenza(),
                documento.getAnagrafica() == null ? null : documento.getAnagrafica().getDenominazione(),
                documento.getTotale(), documento.getValuta(), primaNota == null ? null : primaNota.getId(),
                primaNota == null ? null : primaNota.getStato(), dare, avere,
                false, true, "NON_VERIFICABILI", NOTA
            ));
        }
        righe.sort(Comparator.comparing(ScadenzaDocumentaleResponse::dataScadenza,
            Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(ScadenzaDocumentaleResponse::dataDocumento,
                Comparator.nullsLast(Comparator.naturalOrder())));
        return righe;
    }

    private BigDecimal nvl(BigDecimal valore) {
        return valore == null ? ZERO : valore;
    }
}
