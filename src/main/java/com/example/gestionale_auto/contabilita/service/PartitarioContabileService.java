package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.amministrazione.repository.AnagraficaAmministrativaRepository;
import com.example.gestionale_auto.contabilita.dto.PartitarioContabileRigaResponse;
import com.example.gestionale_auto.contabilita.model.RigaPrimaNota;
import com.example.gestionale_auto.contabilita.repository.RigaPrimaNotaRepository;
import com.example.gestionale_auto.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PartitarioContabileService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final AnagraficaAmministrativaRepository anagrafiche;
    private final RigaPrimaNotaRepository righe;

    @Transactional(readOnly = true)
    public List<PartitarioContabileRigaResponse> partitario(Long anagraficaId, LocalDate dal, LocalDate al) {
        validaIntervallo(dal, al);
        if (!anagrafiche.existsById(anagraficaId)) {
            throw new NotFoundException("Anagrafica amministrativa non trovata: " + anagraficaId);
        }

        BigDecimal saldo = nvl(righe.saldoAperturaAnagrafica(anagraficaId, dal));
        List<PartitarioContabileRigaResponse> risultato = new ArrayList<>();
        if (saldo.compareTo(BigDecimal.ZERO) != 0) {
            BigDecimal dare = saldo.signum() > 0 ? saldo : ZERO;
            BigDecimal avere = saldo.signum() < 0 ? saldo.abs() : ZERO;
            risultato.add(new PartitarioContabileRigaResponse(
                dal.minusDays(1), null, "Saldo iniziale al " + dal,
                null, null, 0, null, null, null, dare, avere, saldo));
        }

        for (RigaPrimaNota riga : righe.findMovimentiAnagrafica(anagraficaId, dal, al)) {
            saldo = saldo.add(nvl(riga.getDare())).subtract(nvl(riga.getAvere()));
            var primaNota = riga.getPrimaNota();
            var documento = primaNota.getDocumento();
            risultato.add(new PartitarioContabileRigaResponse(
                primaNota.getDataRegistrazione(), primaNota.getId(), primaNota.getDescrizione(),
                riga.getContoCodiceSnapshot(), riga.getContoDescrizioneSnapshot(),
                riga.getNumeroRiga(), riga.getDescrizione(),
                documento == null ? null : documento.getId(),
                documento == null ? null : documento.getNumeroDocumento(),
                nvl(riga.getDare()), nvl(riga.getAvere()), saldo));
        }
        return risultato;
    }

    private void validaIntervallo(LocalDate dal, LocalDate al) {
        if (anagraficaDataAssente(dal) || anagraficaDataAssente(al) || dal.isAfter(al)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Intervallo date non valido.");
        }
    }

    private boolean anagraficaDataAssente(LocalDate data) {
        return data == null;
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }
}
