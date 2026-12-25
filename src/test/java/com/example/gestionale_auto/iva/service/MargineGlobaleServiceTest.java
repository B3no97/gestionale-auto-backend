package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.iva.dto.LiquidazioneMargineGlobaleResponse;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.ConfigurazioneIvaRepository;
import com.example.gestionale_auto.iva.repository.OperazioneMargineIvaRepository;
import com.example.gestionale_auto.model.Auto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MargineGlobaleServiceTest {
    @Mock
    private ConfigurazioneIvaRepository configurazioni;
    @Mock
    private OperazioneMargineIvaRepository operazioni;

    private MargineGlobaleService service;

    @BeforeEach
    void setUp() {
        service = new MargineGlobaleService(configurazioni, operazioni);
        ConfigurazioneIva configurazione = new ConfigurazioneIva();
        configurazione.setId(1L);
        configurazione.setRegimeFiscale(ConfigurazioneIva.RegimeFiscale.MARGINE);
        configurazione.setMetodoMargine(MetodoMargine.GLOBALE);
        configurazione.setPeriodicita(PeriodicitaIva.MENSILE);
        configurazione.setStato(StatoConfigurazioneIva.CONFERMATA);
        when(configurazioni.findById(1L)).thenReturn(Optional.of(configurazione));
    }

    @Test
    void riportaEccedenzaNegativaDelMesePrecedente() {
        when(operazioni.findAllByStatoAndDataOperazioneLessThanEqualOrderByDataOperazioneAscIdAsc(
            StatoOperazioneMargineIva.VALIDATA, LocalDate.of(2026, 2, 28))).thenReturn(List.of(
            operazione(1L, TipoOperazioneMargineIva.VENDITA, "600.00", "2026-01-20"),
            operazione(2L, TipoOperazioneMargineIva.ACQUISTO, "1000.00", "2026-01-10"),
            operazione(3L, TipoOperazioneMargineIva.VENDITA, "700.00", "2026-02-20"),
            operazione(4L, TipoOperazioneMargineIva.ACQUISTO, "100.00", "2026-02-10")
        ));

        LiquidazioneMargineGlobaleResponse risultato = service.calcola(
            LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28));

        assertEquals(new BigDecimal("700.00"), risultato.corrispettiviVendita());
        assertEquals(new BigDecimal("100.00"), risultato.acquisti());
        assertEquals(new BigDecimal("400.00"), risultato.eccedenzaNegativaIniziale());
        assertEquals(new BigDecimal("200.00"), risultato.marginePositivoLordo());
        assertEquals(new BigDecimal("0.00"), risultato.eccedenzaNegativaDaRiportare());
        assertEquals(2, risultato.operazioniConsiderate());
    }

    @Test
    void riportaInteramenteIlMargineNegativoDelPeriodo() {
        when(operazioni.findAllByStatoAndDataOperazioneLessThanEqualOrderByDataOperazioneAscIdAsc(
            StatoOperazioneMargineIva.VALIDATA, LocalDate.of(2026, 1, 31))).thenReturn(List.of(
            operazione(1L, TipoOperazioneMargineIva.VENDITA, "100.00", "2026-01-20"),
            operazione(2L, TipoOperazioneMargineIva.ACQUISTO, "500.00", "2026-01-10")
        ));

        LiquidazioneMargineGlobaleResponse risultato = service.calcola(
            LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31));

        assertEquals(new BigDecimal("-400.00"), risultato.margineDelPeriodo());
        assertEquals(new BigDecimal("0.00"), risultato.marginePositivoLordo());
        assertEquals(new BigDecimal("400.00"), risultato.eccedenzaNegativaDaRiportare());
    }

    @Test
    void ripartisceIlMarginePositivoInBaseAiCorrispettiviPerAliquota() {
        when(operazioni.findAllByStatoAndDataOperazioneLessThanEqualOrderByDataOperazioneAscIdAsc(
            StatoOperazioneMargineIva.VALIDATA, LocalDate.of(2026, 1, 31))).thenReturn(List.of(
            operazione(1L, TipoOperazioneMargineIva.VENDITA, "600.00", "2026-01-10", "22.00"),
            operazione(2L, TipoOperazioneMargineIva.VENDITA, "400.00", "2026-01-12", "10.00"),
            operazione(3L, TipoOperazioneMargineIva.ACQUISTO, "800.00", "2026-01-05", null)
        ));

        LiquidazioneMargineGlobaleResponse risultato = service.calcolaPeriodo(
            LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), BigDecimal.ZERO);

        assertEquals(new BigDecimal("200.00"), risultato.marginePositivoLordo());
        assertEquals(2, risultato.ripartizioneAliquote().size());
        assertEquals(new BigDecimal("120.00"), risultato.ripartizioneAliquote().get(1).margineLordo());
        assertEquals(new BigDecimal("80.00"), risultato.ripartizioneAliquote().get(0).margineLordo());
        assertEquals(new BigDecimal("28.91"), risultato.ivaMargineTotale());
    }

    private OperazioneMargineIva operazione(Long id, TipoOperazioneMargineIva tipo,
                                             String importo, String data) {
        return operazione(id, tipo, importo, data,
            tipo == TipoOperazioneMargineIva.VENDITA ? "22.00" : null);
    }

    private OperazioneMargineIva operazione(Long id, TipoOperazioneMargineIva tipo,
                                             String importo, String data, String aliquota) {
        Auto auto = new Auto();
        auto.setId(10L);
        auto.setTarga("AA000AA");
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(20L);
        documento.setNumeroDocumento("DOC-" + id);
        OperazioneMargineIva operazione = new OperazioneMargineIva();
        operazione.setId(id);
        operazione.setAuto(auto);
        operazione.setDocumento(documento);
        operazione.setTipo(tipo);
        operazione.setDataOperazione(LocalDate.parse(data));
        operazione.setImportoLordo(new BigDecimal(importo));
        operazione.setAliquotaIva(aliquota == null ? null : new BigDecimal(aliquota));
        operazione.setStato(StatoOperazioneMargineIva.VALIDATA);
        operazione.setMetodoMargineSnapshot(MetodoMargine.GLOBALE);
        return operazione;
    }
}
