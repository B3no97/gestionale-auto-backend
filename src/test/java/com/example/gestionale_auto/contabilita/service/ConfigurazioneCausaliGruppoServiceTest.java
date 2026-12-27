package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.repository.CausaleContabileRepository;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConfigurazioneCausaliGruppoServiceTest {
    @Test
    void raggruppaSoloPerTipoDirezioneETrattamentoSenzaEsportareAnagrafiche() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
        documento.setDataDocumento(LocalDate.of(2026, 12, 1));
        documento.setTotale(new BigDecimal("122.00"));
        documento.setValuta("EUR");
        documento.setDatiEstratti("{\"directionConfirmed\":\"ACQUISTO\",\"riepiloghiIva\":[{\"trattamento\":\"ORDINARIO\"}]}");

        DocumentoAmministrativoRepository documenti = mock(DocumentoAmministrativoRepository.class);
        CausaleContabileRepository causali = mock(CausaleContabileRepository.class);
        PrimaNotaRepository primaNota = mock(PrimaNotaRepository.class);
        RegistrazioneIvaRepository iva = mock(RegistrazioneIvaRepository.class);
        when(documenti.findAllByOrderByDataDocumentoDescIdDesc()).thenReturn(List.of(documento));
        when(iva.findAllByOrderByDataRegistrazioneDescIdDesc()).thenReturn(List.of());
        when(causali.findAllByTipoDocumentoAndAttivaTrueOrderByIdAsc(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO))
            .thenReturn(List.of());

        var service = new ConfigurazioneCausaliGruppoService(documenti, causali, primaNota, iva, mock(PropostaContabileService.class), new ObjectMapper());
        var gruppi = service.gruppi();

        assertEquals(1, gruppi.size());
        assertEquals("FATTURA_ACQUISTO|ACQUISTO|ORDINARIO", gruppi.get(0).chiave());
        assertEquals(1, gruppi.get(0).documenti());
        assertEquals(new BigDecimal("122.00"), gruppi.get(0).totaleAggregato());
        assertTrue(gruppi.get(0).blocchi().stream().anyMatch(v -> v.contains("Causale non univoca")));
        verifyNoInteractions(primaNota);
    }

    @Test
    void marcaComeDaVerificareLaDirezioneAssente() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setTipo(DocumentoAmministrativo.Tipo.NOTA_CREDITO);
        documento.setStato(DocumentoAmministrativo.Stato.BOZZA);
        documento.setDataDocumento(LocalDate.of(2026, 12, 2));
        documento.setTotale(new BigDecimal("10.00"));
        documento.setValuta("EUR");
        documento.setDatiEstratti("{}");

        DocumentoAmministrativoRepository documenti = mock(DocumentoAmministrativoRepository.class);
        CausaleContabileRepository causali = mock(CausaleContabileRepository.class);
        when(documenti.findAllByOrderByDataDocumentoDescIdDesc()).thenReturn(List.of(documento));
        when(causali.findAllByTipoDocumentoAndAttivaTrueOrderByIdAsc(DocumentoAmministrativo.Tipo.NOTA_CREDITO))
            .thenReturn(List.of());
        RegistrazioneIvaRepository iva = mock(RegistrazioneIvaRepository.class);
        when(iva.findAllByOrderByDataRegistrazioneDescIdDesc()).thenReturn(List.of());

        var service = new ConfigurazioneCausaliGruppoService(documenti, causali, mock(PrimaNotaRepository.class), iva, mock(PropostaContabileService.class), new ObjectMapper());
        var gruppo = service.gruppi().get(0);

        assertEquals("DA_VERIFICARE", gruppo.direzione());
        assertEquals(1, gruppo.bloccati());
        assertFalse(gruppo.blocchi().isEmpty());
    }
}
