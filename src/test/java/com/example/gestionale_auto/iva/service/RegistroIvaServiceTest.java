package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RegistroIvaServiceTest {
    private RegistrazioneIvaRepository registrazioni;
    private RegistroIvaService service;

    @BeforeEach
    void setUp() {
        registrazioni = mock(RegistrazioneIvaRepository.class);
        service = new RegistroIvaService(registrazioni);
    }

    @Test
    void riepilogaAcquistiVenditeMargineEDetraibilitaSenzaCalcolareIlMargine() {
        LocalDate dal = LocalDate.of(2026, 12, 1);
        LocalDate al = LocalDate.of(2026, 12, 31);
        when(registrazioni.findAllByStatoAndDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(
            StatoRegistrazioneIva.VALIDATA, dal, al))
            .thenReturn(List.of(
                registrazione(1L, RegistrazioneIva.Direzione.ACQUISTO,
                    riga(1, "1000.00", "220.00", "22.00", TrattamentoRigaIva.ORDINARIO, "40.00")),
                registrazione(2L, RegistrazioneIva.Direzione.VENDITA,
                    riga(1, "2000.00", "440.00", "22.00", TrattamentoRigaIva.ORDINARIO, null)),
                registrazione(3L, RegistrazioneIva.Direzione.VENDITA,
                    riga(1, "500.00", "0.00", "0.00", TrattamentoRigaIva.REGIME_MARGINE, null))
            ));

        var response = service.registro(dal, al);

        assertEquals(new BigDecimal("1000.00"), response.baseDocumentiAcquistoNonMargine());
        assertEquals(new BigDecimal("220.00"), response.impostaAcquisti());
        assertEquals(new BigDecimal("88.00"), response.impostaDetraibile());
        assertEquals(new BigDecimal("2000.00"), response.baseDocumentiVenditaNonMargine());
        assertEquals(new BigDecimal("440.00"), response.impostaVenditeOrdinarie());
        assertEquals(new BigDecimal("500.00"), response.totaleRiepiloghiVenditeMargine());
        assertEquals(3, response.righe().size());
        assertEquals(new BigDecimal("88.00"), response.righe().get(0).impostaDetraibile());
    }

    private RegistrazioneIva registrazione(Long id, RegistrazioneIva.Direzione direzione, RigaRegistrazioneIva riga) {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(id + 100);
        documento.setNumeroDocumento("FT-" + id);
        documento.setDataDocumento(LocalDate.of(2026, 12, 10));
        RegistrazioneIva registrazione = new RegistrazioneIva();
        registrazione.setId(id);
        registrazione.setDocumento(documento);
        registrazione.setDataRegistrazione(LocalDate.of(2026, 12, 10));
        registrazione.setDirezione(direzione);
        registrazione.setTipoDocumentoXml("TD01");
        registrazione.setStato(StatoRegistrazioneIva.VALIDATA);
        registrazione.aggiungiRiga(riga);
        return registrazione;
    }

    private RigaRegistrazioneIva riga(int numero, String imponibile, String imposta, String aliquota,
                                      TrattamentoRigaIva trattamento, String detraibilita) {
        RigaRegistrazioneIva riga = new RigaRegistrazioneIva();
        riga.setNumeroRiga(numero);
        riga.setImponibile(new BigDecimal(imponibile));
        riga.setImposta(new BigDecimal(imposta));
        riga.setAliquotaIva(new BigDecimal(aliquota));
        riga.setTrattamento(trattamento);
        riga.setPercentualeDetraibilita(detraibilita == null ? null : new BigDecimal(detraibilita));
        return riga;
    }
}
