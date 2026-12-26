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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MargineGlobaleServiceEqualRatesTest {
    @Mock private ConfigurazioneIvaRepository configurazioni;
    @Mock private OperazioneMargineIvaRepository operazioni;
    private MargineGlobaleService service;

    @BeforeEach void setUp() {
        service=new MargineGlobaleService(configurazioni,operazioni);
        ConfigurazioneIva config=new ConfigurazioneIva();
        config.setId(1L); config.setRegimeFiscale(ConfigurazioneIva.RegimeFiscale.MARGINE);
        config.setMetodoMargine(MetodoMargine.GLOBALE); config.setPeriodicita(PeriodicitaIva.MENSILE);
        config.setStato(StatoConfigurazioneIva.CONFERMATA);
        when(configurazioni.findById(1L)).thenReturn(Optional.of(config));
    }
    @Test void aliquoteConCorrispettiviUgualiSiRipartisconoSenzaDuplicareIlMargine() {
        when(operazioni.findAllByStatoAndDataOperazioneLessThanEqualOrderByDataOperazioneAscIdAsc(
            StatoOperazioneMargineIva.VALIDATA,LocalDate.of(2026,1,31))).thenReturn(List.of(
            op(1L,"10000.00","22.00"),op(2L,"10000.00","10.00")));
        LiquidazioneMargineGlobaleResponse r=service.calcolaPeriodo(LocalDate.of(2026,1,1),LocalDate.of(2026,1,31),BigDecimal.ZERO);
        assertEquals(new BigDecimal("20000.00"),r.marginePositivoLordo());
        assertEquals(new BigDecimal("10000.00"),r.ripartizioneAliquote().get(0).margineLordo());
        assertEquals(new BigDecimal("10000.00"),r.ripartizioneAliquote().get(1).margineLordo());
        assertEquals(new BigDecimal("2712.37"),r.ivaMargineTotale());
    }
    private OperazioneMargineIva op(Long id,String amount,String rate) {
        Auto auto=new Auto(); auto.setId(1L); auto.setTarga("AA000AA");
        DocumentoAmministrativo doc=new DocumentoAmministrativo(); doc.setId(10L); doc.setNumeroDocumento("TEST-"+id);
        OperazioneMargineIva op=new OperazioneMargineIva(); op.setId(id); op.setAuto(auto); op.setDocumento(doc);
        op.setTipo(TipoOperazioneMargineIva.VENDITA); op.setDataOperazione(LocalDate.of(2026,1,10));
        op.setImportoLordo(new BigDecimal(amount)); op.setAliquotaIva(new BigDecimal(rate));
        op.setStato(StatoOperazioneMargineIva.VALIDATA); op.setMetodoMargineSnapshot(MetodoMargine.GLOBALE);
        return op;
    }
}
