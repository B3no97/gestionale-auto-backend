package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.iva.dto.CalcoloMargineIvaRequest;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import com.example.gestionale_auto.model.Auto;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CalcoloMargineIvaServiceTest {
    private ConfigurazioneIvaVersioneRepository configurazioni;
    private OperazioneMargineIvaRepository operazioni;
    private RegimeIvaVeicoloRepository regimi;
    private CalcoloMargineIvaRepository calcoli;
    private CalcoloMargineIvaService service;

    @BeforeEach
    void setUp() {
        configurazioni = mock(ConfigurazioneIvaVersioneRepository.class);
        operazioni = mock(OperazioneMargineIvaRepository.class);
        regimi = mock(RegimeIvaVeicoloRepository.class);
        calcoli = mock(CalcoloMargineIvaRepository.class);
        service = new CalcoloMargineIvaService(configurazioni, operazioni, regimi, calcoli, new ObjectMapper());
    }

    @Test
    void calcolaMargineGlobaleCompensandoIlRiportoNegativo() {
        LocalDate dal = LocalDate.of(2026, 12, 1);
        LocalDate al = LocalDate.of(2026, 12, 31);
        Auto auto = auto();
        when(configurazioni.findFirstByValidaDalLessThanEqualOrderByValidaDalDesc(dal)).thenReturn(Optional.of(configurazione(MetodoMargine.GLOBALE)));
        when(calcoli.findByDataInizioAndDataFine(dal, al)).thenReturn(Optional.empty());
        when(calcoli.existsByDataInizioAfterAndStato(dal, StatoCalcoloMargineIva.CONFERMATO)).thenReturn(false);
        when(calcoli.findFirstByDataFineBeforeAndStatoOrderByDataFineDesc(dal, StatoCalcoloMargineIva.CONFERMATO))
            .thenReturn(Optional.empty());
        when(operazioni.findAllByDataOperazioneLessThanEqualOrderByDataOperazioneAscIdAsc(al))
            .thenReturn(List.of(
                operazione(1L, auto, DocumentoAmministrativo.Tipo.ATTO_ACQUISTO,
                    TipoOperazioneMargineIva.ACQUISTO, "10000.00", dal, MetodoMargine.GLOBALE),
                operazione(2L, auto, DocumentoAmministrativo.Tipo.ATTO_VENDITA,
                    TipoOperazioneMargineIva.VENDITA, "15000.00", dal.plusDays(10), MetodoMargine.GLOBALE),
                operazione(3L, auto, DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
                    TipoOperazioneMargineIva.RIPARAZIONE, "1000.00", dal.plusDays(5), MetodoMargine.GLOBALE),
                operazione(4L, auto, DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
                    TipoOperazioneMargineIva.SPESA_ACCESSORIA_ACQUISTO, "500.00", dal.plusDays(6), MetodoMargine.GLOBALE)
            ));
        when(regimi.findByAutoId(5L)).thenReturn(Optional.of(regime(auto, MetodoMargine.GLOBALE)));
        when(calcoli.save(any(CalcoloMargineIva.class))).thenAnswer(invocation -> {
            CalcoloMargineIva c = invocation.getArgument(0);
            c.setId(50L);
            return c;
        });

        var response = service.creaBozza(new CalcoloMargineIvaRequest(
            dal, al, new BigDecimal("1000.00"), "Saldo negativo riportato verificato sul registro precedente"));

        assertEquals(new BigDecimal("3500.00"), response.marginePeriodo());
        assertEquals(new BigDecimal("1000.00"), response.margineNegativoPregresso());
        assertEquals(new BigDecimal("2500.00"), response.margineImponibileLordo());
        assertEquals(new BigDecimal("2049.18"), response.imponibile());
        assertEquals(new BigDecimal("450.82"), response.imposta());
        assertEquals(BigDecimal.ZERO.setScale(2), response.margineNegativoRiportabile());
        assertEquals(StatoCalcoloMargineIva.BOZZA, response.stato());
    }

    @Test
    void calcolaIlMargineAnaliticoPerSingoloVeicolo() {
        LocalDate dal = LocalDate.of(2027, 1, 1);
        LocalDate al = LocalDate.of(2027, 1, 31);
        Auto auto = auto();
        when(configurazioni.findFirstByValidaDalLessThanEqualOrderByValidaDalDesc(dal)).thenReturn(Optional.of(configurazione(MetodoMargine.ANALITICO)));
        when(calcoli.findByDataInizioAndDataFine(dal, al)).thenReturn(Optional.empty());
        when(operazioni.findAllByDataOperazioneLessThanEqualOrderByDataOperazioneAscIdAsc(al))
            .thenReturn(List.of(
                operazione(10L, auto, DocumentoAmministrativo.Tipo.ATTO_ACQUISTO,
                    TipoOperazioneMargineIva.ACQUISTO, "10000.00", dal, MetodoMargine.ANALITICO),
                operazione(11L, auto, DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
                    TipoOperazioneMargineIva.RIPARAZIONE, "500.00", dal.plusDays(4), MetodoMargine.ANALITICO),
                operazione(12L, auto, DocumentoAmministrativo.Tipo.ATTO_VENDITA,
                    TipoOperazioneMargineIva.VENDITA, "15000.00", dal.plusDays(20), MetodoMargine.ANALITICO)
            ));
        when(regimi.findByAutoId(5L)).thenReturn(Optional.of(regime(auto, MetodoMargine.ANALITICO)));
        when(calcoli.save(any(CalcoloMargineIva.class))).thenAnswer(invocation -> {
            CalcoloMargineIva c = invocation.getArgument(0);
            c.setId(51L);
            return c;
        });

        var response = service.creaBozza(new CalcoloMargineIvaRequest(dal, al, null, null));

        assertEquals(new BigDecimal("4500.00"), response.marginePeriodo());
        assertEquals(new BigDecimal("4500.00"), response.margineImponibileLordo());
        assertEquals(new BigDecimal("3688.52"), response.imponibile());
        assertEquals(new BigDecimal("811.48"), response.imposta());
        assertEquals(1, response.righe().size());
    }

    @Test
    void bloccaLaConfermaSeLeOperazioniCambianoDopoLaBozza() {
        LocalDate dal = LocalDate.of(2026, 12, 1);
        LocalDate al = LocalDate.of(2026, 12, 31);
        Auto auto = auto();
        var originali = List.of(
            operazione(1L, auto, DocumentoAmministrativo.Tipo.ATTO_ACQUISTO,
                TipoOperazioneMargineIva.ACQUISTO, "10000.00", dal, MetodoMargine.GLOBALE),
            operazione(2L, auto, DocumentoAmministrativo.Tipo.ATTO_VENDITA,
                TipoOperazioneMargineIva.VENDITA, "15000.00", dal.plusDays(10), MetodoMargine.GLOBALE)
        );
        when(configurazioni.findFirstByValidaDalLessThanEqualOrderByValidaDalDesc(dal))
            .thenReturn(Optional.of(configurazione(MetodoMargine.GLOBALE)));
        when(calcoli.findByDataInizioAndDataFine(dal, al)).thenReturn(Optional.empty());
        when(calcoli.existsByDataInizioAfterAndStato(dal, StatoCalcoloMargineIva.BOZZA)).thenReturn(false);
        when(calcoli.existsByDataInizioAfterAndStato(dal, StatoCalcoloMargineIva.CONFERMATO)).thenReturn(false);
        when(calcoli.existsByDataFineBeforeAndStato(dal, StatoCalcoloMargineIva.BOZZA)).thenReturn(false);
        when(calcoli.findFirstByDataFineBeforeAndStatoOrderByDataFineDesc(dal, StatoCalcoloMargineIva.CONFERMATO))
            .thenReturn(Optional.empty());
        when(operazioni.findAllByDataOperazioneLessThanEqualOrderByDataOperazioneAscIdAsc(al))
            .thenReturn(originali);
        when(regimi.findByAutoId(5L)).thenReturn(Optional.of(regime(auto, MetodoMargine.GLOBALE)));
        AtomicReference<CalcoloMargineIva> calcoloSalvato = new AtomicReference<>();
        when(calcoli.save(any(CalcoloMargineIva.class))).thenAnswer(invocation -> {
            CalcoloMargineIva calcolo = invocation.getArgument(0);
            calcolo.setId(60L);
            calcoloSalvato.set(calcolo);
            return calcolo;
        });

        service.creaBozza(new CalcoloMargineIvaRequest(
            dal, al, BigDecimal.ZERO.setScale(2), "Saldo iniziale verificato su registri storici"));
        when(calcoli.findWithRowsById(60L)).thenReturn(Optional.of(calcoloSalvato.get()));
        var modificati = List.of(
            operazione(1L, auto, DocumentoAmministrativo.Tipo.ATTO_ACQUISTO,
                TipoOperazioneMargineIva.ACQUISTO, "11000.00", dal, MetodoMargine.GLOBALE),
            originali.get(1)
        );
        when(operazioni.findAllByDataOperazioneLessThanEqualOrderByDataOperazioneAscIdAsc(al))
            .thenReturn(modificati);
        org.mockito.Mockito.clearInvocations(calcoli);

        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            () -> service.conferma(60L));
        verify(calcoli, never()).save(any(CalcoloMargineIva.class));
    }

    private ConfigurazioneIvaVersione configurazione(MetodoMargine metodo) {
        ConfigurazioneIvaVersione c = new ConfigurazioneIvaVersione();
        c.setPartitaIva("02774460204");
        c.setRegimeFiscale(ConfigurazioneIva.RegimeFiscale.MARGINE);
        c.setMetodoMargine(metodo);
        c.setPeriodicita(PeriodicitaIva.MENSILE);
        c.setValidaDal(LocalDate.of(2026, 1, 1));
        if (metodo == MetodoMargine.ANALITICO) {
            c.setDataOpzioneMetodo(LocalDate.of(2026, 1, 1));
            c.setRiferimentoOpzioneMetodo("Opzione comunicata - protocollo di prova");
        }
        return c;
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

    private RegimeIvaVeicolo regime(Auto auto, MetodoMargine metodo) {
        RegimeIvaVeicolo regime = new RegimeIvaVeicolo();
        regime.setAuto(auto);
        regime.setStatoVerifica(StatoVerificaIva.VALIDATO);
        regime.setTrattamento(TrattamentoIva.REGIME_MARGINE);
        regime.setMetodoMargine(metodo);
        return regime;
    }

    private OperazioneMargineIva operazione(Long id, Auto auto, DocumentoAmministrativo.Tipo tipoDocumento,
                                            TipoOperazioneMargineIva tipo, String importo, LocalDate data,
                                            MetodoMargine metodo) {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(id + 100);
        documento.setTipo(tipoDocumento);
        documento.setDataDocumento(data);
        documento.setNumeroDocumento("DOC-" + id);
        OperazioneMargineIva operazione = new OperazioneMargineIva();
        operazione.setId(id);
        operazione.setAuto(auto);
        operazione.setDocumento(documento);
        operazione.setTipo(tipo);
        operazione.setDataOperazione(data);
        operazione.setImportoLordo(new BigDecimal(importo));
        operazione.setRiferimentoRiga("Costo inerente all'acquisto/riattamento");
        operazione.setStato(StatoOperazioneMargineIva.VALIDATA);
        operazione.setMetodoMargineSnapshot(metodo);
        operazione.setCreataDa("test");
        return operazione;
    }
}
