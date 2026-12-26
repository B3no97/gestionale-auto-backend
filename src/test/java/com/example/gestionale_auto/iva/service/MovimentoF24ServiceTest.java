package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.iva.dto.CreaMovimentoF24Request;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.LiquidazionePeriodicaIvaRepository;
import com.example.gestionale_auto.iva.repository.MovimentoF24Repository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MovimentoF24ServiceTest {
    @Mock private MovimentoF24Repository movimenti;
    @Mock private LiquidazionePeriodicaIvaRepository liquidazioni;
    private MovimentoF24Service service;

    @BeforeEach
    void setUp() {
        service = new MovimentoF24Service(movimenti, liquidazioni);
    }

    @Test
    void creaMovimentoCollegatoSoloAUnaLiquidazioneConfermata() {
        LiquidazionePeriodicaIva liquidazione = new LiquidazionePeriodicaIva();
        liquidazione.setId(7L);
        liquidazione.setDal(LocalDate.of(2026, 1, 1));
        liquidazione.setAl(LocalDate.of(2026, 1, 31));
        liquidazione.setStato(StatoLiquidazionePeriodicaIva.CONFERMATA);
        when(liquidazioni.findById(7L)).thenReturn(Optional.of(liquidazione));
        when(movimenti.save(any(MovimentoF24.class))).thenAnswer(invocation -> {
            MovimentoF24 entity = invocation.getArgument(0);
            entity.setId(3L);
            return entity;
        });

        var response = service.crea(new CreaMovimentoF24Request(
            LocalDate.of(2026, 2, 16), "PROT-123", "6001", 2026,
            new BigDecimal("120.00"), new BigDecimal("20.00"), 7L, "Pagamento IVA"));

        assertEquals(3L, response.id());
        assertEquals(new BigDecimal("100.00"), response.saldoNetto());
        assertEquals(7L, response.liquidazioneId());
        assertEquals(StatoMovimentoF24.DA_VERIFICARE, response.stato());
    }

    @Test
    void rifiutaCollegamentoAUnaLiquidazioneNonConfermata() {
        LiquidazionePeriodicaIva liquidazione = new LiquidazionePeriodicaIva();
        liquidazione.setId(7L);
        liquidazione.setStato(StatoLiquidazionePeriodicaIva.BOZZA);
        when(liquidazioni.findById(7L)).thenReturn(Optional.of(liquidazione));

        assertThrows(ResponseStatusException.class, () -> service.crea(new CreaMovimentoF24Request(
            LocalDate.of(2026, 2, 16), null, "6001", 2026,
            new BigDecimal("120.00"), BigDecimal.ZERO, 7L, null)));
        verify(movimenti, never()).save(any());
    }

    @Test
    void nonConsenteMovimentoSenzaImporti() {
        assertThrows(ResponseStatusException.class, () -> service.crea(new CreaMovimentoF24Request(
            LocalDate.of(2026, 2, 16), null, "6001", 2026,
            BigDecimal.ZERO, BigDecimal.ZERO, null, null)));
    }

    @Test
    void annullaSoloMovimentoTestConEtichettaEConservaAudit() {
        MovimentoF24 movimento = new MovimentoF24();
        movimento.setId(5L);
        movimento.setStato(StatoMovimentoF24.DA_VERIFICARE);
        movimento.setDataPagamento(LocalDate.of(2026, 12, 26));
        movimento.setProtocollo("TEST-20261226");
        movimento.setCodiceTributo("6035");
        movimento.setAnnoRiferimento(2026);
        movimento.setImportoDebito(new BigDecimal("1.00"));
        movimento.setImportoCredito(BigDecimal.ZERO);
        movimento.setCreatoDa("test");
        when(movimenti.findById(5L)).thenReturn(Optional.of(movimento));
        when(movimenti.save(movimento)).thenReturn(movimento);

        var response = service.annullaSoloTest(5L, "Pulizia record F24 sintetico");

        assertEquals(StatoMovimentoF24.ANNULLATO, response.stato());
        assertEquals("TEST-20261226", response.protocollo());
        assertNotNull(response.annullatoIl());
        assertEquals("Pulizia record F24 sintetico", response.motivoAnnullamento());
        verify(movimenti).save(movimento);
    }

    @Test
    void annullaSoloTestRifiutaMovimentiSenzaEtichettaTest() {
        MovimentoF24 movimento = new MovimentoF24();
        movimento.setId(5L);
        movimento.setStato(StatoMovimentoF24.DA_VERIFICARE);
        movimento.setProtocollo("PROT-REALE");
        movimento.setNote("Pagamento IVA");
        when(movimenti.findById(5L)).thenReturn(Optional.of(movimento));

        assertThrows(ResponseStatusException.class,
            () -> service.annullaSoloTest(5L, "Pulizia"));
        verify(movimenti, never()).save(any());
    }

    @Test
    void validaSoloMovimentiInVerifica() {
        MovimentoF24 movimento = new MovimentoF24();
        movimento.setId(5L);
        movimento.setStato(StatoMovimentoF24.DA_VERIFICARE);
        movimento.setDataPagamento(LocalDate.of(2026, 2, 16));
        movimento.setCodiceTributo("6001");
        movimento.setAnnoRiferimento(2026);
        movimento.setImportoDebito(new BigDecimal("100.00"));
        movimento.setImportoCredito(BigDecimal.ZERO);
        when(movimenti.findById(5L)).thenReturn(Optional.of(movimento));
        when(movimenti.save(movimento)).thenReturn(movimento);

        var response = service.valida(5L);

        assertEquals(StatoMovimentoF24.VALIDATO, response.stato());
        assertNotNull(response.validatoIl());
    }
}
