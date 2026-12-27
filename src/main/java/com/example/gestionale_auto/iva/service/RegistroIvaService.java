package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.iva.dto.RegistroIvaRigaResponse;
import com.example.gestionale_auto.iva.dto.RegistroIvaRiepilogoResponse;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class RegistroIvaService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private final RegistrazioneIvaRepository registrazioni;

    @Transactional(readOnly = true)
    public RegistroIvaRiepilogoResponse registro(LocalDate dal, LocalDate al) {
        if (dal == null || al == null || dal.isAfter(al)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Intervallo date non valido.");
        }
        List<RegistrazioneIva> documenti = registrazioni.findAllByStatoAndDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(
            StatoRegistrazioneIva.VALIDATA, dal, al);
        List<RegistroIvaRigaResponse> righe = new ArrayList<>();
        BigDecimal baseAcquistiNonMargine = ZERO;
        BigDecimal impostaAcquisti = ZERO;
        BigDecimal impostaDetraibile = ZERO;
        BigDecimal baseVenditeNonMargine = ZERO;
        BigDecimal impostaVendite = ZERO;
        BigDecimal totaleRiepiloghiMargine = ZERO;

        for (RegistrazioneIva registrazione : documenti) {
            var documento = registrazione.getDocumento();
            for (RigaRegistrazioneIva riga : registrazione.getRighe()) {
                BigDecimal detraibile = calcolaImpostaDetraibile(registrazione.getDirezione(), riga);
                righe.add(new RegistroIvaRigaResponse(registrazione.getId(), documento.getId(),
                    documento.getNumeroDocumento(), documento.getDataDocumento(), registrazione.getDataRegistrazione(),
                    registrazione.getRegistroProtocollo(), registrazione.getAnnoProtocollo(), registrazione.getNumeroProtocollo(),
                    registrazione.getDirezione(), registrazione.getTipoDocumentoXml(), riga.getNumeroRiga(),
                    riga.getAliquotaIva(), riga.getNatura(), riga.getImponibile(), riga.getImposta(),
                    riga.getTrattamento(), riga.getPercentualeDetraibilita(), detraibile,
                    riga.getEsigibilitaIva(), riga.getRiferimentoNormativo()));

                if (riga.getTrattamento() == TrattamentoRigaIva.REGIME_MARGINE) {
                    if (registrazione.getDirezione() == RegistrazioneIva.Direzione.VENDITA) {
                        totaleRiepiloghiMargine = totaleRiepiloghiMargine.add(nvl(riga.getImponibile()));
                    }
                    continue;
                }

                if (registrazione.getDirezione() == RegistrazioneIva.Direzione.ACQUISTO) {
                    baseAcquistiNonMargine = baseAcquistiNonMargine.add(nvl(riga.getImponibile()));
                    impostaAcquisti = impostaAcquisti.add(nvl(riga.getImposta()));
                    impostaDetraibile = impostaDetraibile.add(detraibile);
                } else if (registrazione.getDirezione() == RegistrazioneIva.Direzione.VENDITA) {
                    baseVenditeNonMargine = baseVenditeNonMargine.add(nvl(riga.getImponibile()));
                    if (riga.getTrattamento() == TrattamentoRigaIva.ORDINARIO) {
                        impostaVendite = impostaVendite.add(nvl(riga.getImposta()));
                    }
                }
            }
        }

        return new RegistroIvaRiepilogoResponse(dal, al, baseAcquistiNonMargine, impostaAcquisti,
            impostaDetraibile, baseVenditeNonMargine, impostaVendite, totaleRiepiloghiMargine, righe);
    }

    private BigDecimal calcolaImpostaDetraibile(RegistrazioneIva.Direzione direzione, RigaRegistrazioneIva riga) {
        if (direzione != RegistrazioneIva.Direzione.ACQUISTO
                || riga.getTrattamento() != TrattamentoRigaIva.ORDINARIO
                || riga.getPercentualeDetraibilita() == null) {
            return ZERO;
        }
        return nvl(riga.getImposta())
            .multiply(riga.getPercentualeDetraibilita())
            .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }
}
