package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class OperazioniMargineIvaServiceTest {
    private OperazioneMargineIvaRepository operazioni;
    private EventoOperazioneMargineIvaRepository eventi;
    private AutoRepository autoRepository;
    private DocumentoAmministrativoRepository documenti;
    private RegimeIvaVeicoloRepository regimi;
    private ConfigurazioneIvaRepository configurazioni;
    private LiquidazioneMargineGlobaleRepository liquidazioni;
    private OperazioniMargineIvaService service;

    @BeforeEach
    void setUp() {
        operazioni = mock(OperazioneMargineIvaRepository.class);
        eventi = mock(EventoOperazioneMargineIvaRepository.class);
        autoRepository = mock(AutoRepository.class);
        documenti = mock(DocumentoAmministrativoRepository.class);
        regimi = mock(RegimeIvaVeicoloRepository.class);
        configurazioni = mock(ConfigurazioneIvaRepository.class);
        liquidazioni = mock(LiquidazioneMargineGlobaleRepository.class);
        service = new OperazioniMargineIvaService(operazioni, eventi, autoRepository, documenti, regimi, configurazioni, liquidazioni, new ObjectMapper());
    }



    @Test
    void bloccaCreazioneOperazioneMargineSuDocumentoArchiviato() {
        Auto auto = new Auto(); auto.setId(1L);
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(2L); documento.setStato(DocumentoAmministrativo.Stato.ARCHIVIATO);
        when(autoRepository.findById(1L)).thenReturn(Optional.of(auto));
        when(documenti.findById(2L)).thenReturn(Optional.of(documento));
        var request = new com.example.gestionale_auto.iva.dto.OperazioneMargineIvaRequest(
            1L, 2L, TipoOperazioneMargineIva.ACQUISTO, new BigDecimal("100.00"),
            new BigDecimal("22.00"), "1", null);
        assertThrows(ResponseStatusException.class, () -> service.crea(request));
        verify(operazioni, never()).save(any());
    }

    @Test
    void bloccaCreazioneOperazioneMargineSuDocumentoArchiviato() {
        Auto auto = new Auto(); auto.setId(1L);
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(2L); documento.setStato(DocumentoAmministrativo.Stato.ARCHIVIATO);
        when(autoRepository.findById(1L)).thenReturn(Optional.of(auto));
        when(documenti.findById(2L)).thenReturn(Optional.of(documento));
        var request = new com.example.gestionale_auto.iva.dto.OperazioneMargineIvaRequest(
            1L, 2L, TipoOperazioneMargineIva.ACQUISTO, new BigDecimal("100.00"),
            new BigDecimal("22.00"), "1", null);
        assertThrows(ResponseStatusException.class, () -> service.crea(request));
        verify(operazioni, never()).save(any());
    }

    @Test
    void creaBozzaCollegataAlVeicoloEAllaFattura() {
        Auto auto = auto();
        DocumentoAmministrativo documento = documento(DocumentoAmministrativo.Tipo.ATTO_ACQUISTO);
        when(autoRepository.findById(5L)).thenReturn(Optional.of(auto));
        when(documenti.findById(20L)).thenReturn(Optional.of(documento));
        when(operazioni.findByDocumentoIdAndAutoIdAndTipo(20L, 5L, TipoOperazioneMargineIva.ACQUISTO))
            .thenReturn(Optional.empty());
        when(operazioni.save(any(OperazioneMargineIva.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.crea(new com.example.gestionale_auto.iva.dto.OperazioneMargineIvaRequest(
            5L, 20L, TipoOperazioneMargineIva.ACQUISTO, new BigDecimal("12500.00"), null, "Veicolo AB123CD", null));

        assertEquals(5L, response.autoId());
        assertEquals(20L, response.documentoId());
        assertEquals(LocalDate.of(2026, 11, 10), response.dataOperazione());
        assertEquals(StatoOperazioneMargineIva.DA_VERIFICARE, response.stato());
        verify(eventi).save(any(EventoOperazioneMargineIva.class));
    }


    @Test
    void creaVenditaConAliquotaEVerificaNaturaN5() {
        Auto auto = auto();
        DocumentoAmministrativo documento = documento(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        documento.setDatiEstratti("{\"riepiloghiIva\":[{\"natura\":\"N5\",\"aliquotaIva\":0}]}");
        when(autoRepository.findById(5L)).thenReturn(Optional.of(auto));
        when(documenti.findById(20L)).thenReturn(Optional.of(documento));
        when(operazioni.findByDocumentoIdAndAutoIdAndTipo(20L, 5L, TipoOperazioneMargineIva.VENDITA))
            .thenReturn(Optional.empty());
        when(operazioni.save(any(OperazioneMargineIva.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.crea(new com.example.gestionale_auto.iva.dto.OperazioneMargineIvaRequest(
            5L, 20L, TipoOperazioneMargineIva.VENDITA, new BigDecimal("18000.00"),
            new BigDecimal("22.00"), "Vendita AB123CD", null));

        assertEquals(new BigDecimal("22.00"), response.aliquotaIva());
        assertEquals(StatoOperazioneMargineIva.DA_VERIFICARE, response.stato());
    }

    @Test
    void rifiutaVenditaXmlConNaturaNonImponibileNonGestita() {
        Auto auto = auto();
        DocumentoAmministrativo documento = documento(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        documento.setDatiEstratti("{\"riepiloghiIva\":[{\"natura\":\"N3.1\",\"aliquotaIva\":0}]}");
        when(autoRepository.findById(5L)).thenReturn(Optional.of(auto));
        when(documenti.findById(20L)).thenReturn(Optional.of(documento));

        assertThrows(ResponseStatusException.class, () -> service.crea(
            new com.example.gestionale_auto.iva.dto.OperazioneMargineIvaRequest(
                5L, 20L, TipoOperazioneMargineIva.VENDITA, new BigDecimal("18000.00"),
                new BigDecimal("22.00"), "Vendita AB123CD", null)));
    }

    @Test
    void impedisceDiValidareOperazioneSeIlVeicoloNonEClassificato() {
        Auto auto = auto();
        DocumentoAmministrativo documento = documento(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        OperazioneMargineIva operazione = operazione(auto, documento, TipoOperazioneMargineIva.VENDITA);
        when(operazioni.findById(30L)).thenReturn(Optional.of(operazione));
        when(regimi.findByAutoId(5L)).thenReturn(Optional.empty());

        assertThrows(ResponseStatusException.class, () -> service.valida(30L, "Controllo"));
        verify(operazioni, never()).save(any());
    }

    @Test
    void validaEConservaIlRiferimentoNormativoInBaseAllaData() {
        Auto auto = auto();
        DocumentoAmministrativo documento = documento(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        documento.setDataDocumento(LocalDate.of(2027, 1, 5));
        OperazioneMargineIva operazione = operazione(auto, documento, TipoOperazioneMargineIva.VENDITA);
        operazione.setId(31L);
        RegimeIvaVeicolo regime = new RegimeIvaVeicolo();
        regime.setAuto(auto);
        regime.setStatoVerifica(StatoVerificaIva.VALIDATO);
        regime.setTrattamento(TrattamentoIva.REGIME_MARGINE);
        regime.setMetodoMargine(MetodoMargine.GLOBALE);
        when(operazioni.findById(31L)).thenReturn(Optional.of(operazione));
        when(regimi.findByAutoId(5L)).thenReturn(Optional.of(regime));
        when(configurazioni.findById(1L)).thenReturn(Optional.empty());
        when(operazioni.save(any(OperazioneMargineIva.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.valida(31L, "Verificato con atto e classificazione");

        assertEquals(StatoOperazioneMargineIva.VALIDATA, response.stato());
        assertEquals(MetodoMargine.GLOBALE, response.metodoMargineSnapshot());
        assertTrue(response.riferimentoNormativo().contains("art. 143"));
        assertTrue(response.riferimentoNormativo().contains("art. 145"));
        verify(eventi).save(any(EventoOperazioneMargineIva.class));
    }

    private Auto auto() {
        Auto auto = new Auto();
        auto.setId(5L);
        auto.setTarga("AB123CD");
        auto.setMarca("Fiat");
        auto.setModello("Panda");
        auto.setStato(Auto.StatoAuto.Venduta);
        return auto;
    }

    private DocumentoAmministrativo documento(DocumentoAmministrativo.Tipo tipo) {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(20L);
        documento.setTipo(tipo);
        documento.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
        documento.setNumeroDocumento("DOC-20");
        documento.setDataDocumento(LocalDate.of(2026, 11, 10));
        return documento;
    }

    private OperazioneMargineIva operazione(Auto auto, DocumentoAmministrativo documento,
                                             TipoOperazioneMargineIva tipo) {
        OperazioneMargineIva operazione = new OperazioneMargineIva();
        operazione.setAuto(auto);
        operazione.setDocumento(documento);
        operazione.setTipo(tipo);
        operazione.setDataOperazione(documento.getDataDocumento());
        operazione.setImportoLordo(new BigDecimal("15000.00"));
        if (tipo == TipoOperazioneMargineIva.VENDITA) operazione.setAliquotaIva(new BigDecimal("22.00"));
        operazione.setStato(StatoOperazioneMargineIva.DA_VERIFICARE);
        operazione.setCreataDa("test");
        return operazione;
    }
}
