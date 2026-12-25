package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RiconoscimentoVeicoloServiceTest {
    private AutoRepository autoRepository;
    private RiconoscimentoVeicoloService service;

    @BeforeEach
    void setUp() {
        autoRepository = mock(AutoRepository.class);
        service = new RiconoscimentoVeicoloService(autoRepository, new ObjectMapper());
    }

    @Test
    void collegaIlVeicoloQuandoIlTelaioEEsatto() {
        Auto auto = auto(1L, "AB123CD", "ZFA3120000J123456");
        when(autoRepository.findByTelaioIgnoreCase("ZFA3120000J123456")).thenReturn(Optional.of(auto));
        when(autoRepository.findByTargaIgnoreCase("AB123CD")).thenReturn(Optional.of(auto));

        var risultato = service.riconosci(snapshot("PARSING_XML",
            "ZFA3120000J123456", "AB123CD"));

        assertEquals("ASSOCIATO_TELAIO", risultato.stato());
        assertSame(auto, risultato.veicolo());
    }

    @Test
    void collegaIlVeicoloPerTargaQuandoIlTelaioNonEIndicato() {
        Auto auto = auto(2L, "AB123CD", null);
        when(autoRepository.findByTargaIgnoreCase("AB123CD")).thenReturn(Optional.of(auto));

        var risultato = service.riconosci(snapshot("PDF_TEXT", null, "AB123CD"));

        assertEquals("ASSOCIATO_TARGA", risultato.stato());
        assertSame(auto, risultato.veicolo());
        verify(autoRepository, never()).findByTelaioIgnoreCase(anyString());
    }

    @Test
    void nonCollegaSeTelaioETargaIndividuanoDueVeicoliDiversi() {
        Auto perTelaio = auto(1L, "AA111AA", "ZFA3120000J123456");
        Auto perTarga = auto(2L, "AB123CD", null);
        when(autoRepository.findByTelaioIgnoreCase("ZFA3120000J123456")).thenReturn(Optional.of(perTelaio));
        when(autoRepository.findByTargaIgnoreCase("AB123CD")).thenReturn(Optional.of(perTarga));

        var risultato = service.riconosci(snapshot("PARSING_XML",
            "ZFA3120000J123456", "AB123CD"));

        assertEquals("CONFLITTO", risultato.stato());
        assertNull(risultato.veicolo());
    }

    @Test
    void nonCollegaQuandoIlTelaioPresenteNelDocumentoContraddiceIlVeicoloTrovatoPerTarga() {
        Auto auto = auto(3L, "AB123CD", "WVWZZZ1JZXW000001");
        when(autoRepository.findByTelaioIgnoreCase("ZFA3120000J123456")).thenReturn(Optional.empty());
        when(autoRepository.findByTargaIgnoreCase("AB123CD")).thenReturn(Optional.of(auto));

        var risultato = service.riconosci(snapshot("PARSING_XML",
            "ZFA3120000J123456", "AB123CD"));

        assertEquals("CONFLITTO", risultato.stato());
        assertNull(risultato.veicolo());
    }

    @Test
    void nonUsaTargaEstrattaDaOcrSenzaVerifica() {
        Auto auto = auto(4L, "AB123CD", null);
        when(autoRepository.findByTargaIgnoreCase("AB123CD")).thenReturn(Optional.of(auto));

        var risultato = service.riconosci(snapshot("TESSERACT_OCR", null, "AB123CD"));

        assertEquals("DA_VERIFICARE", risultato.stato());
        assertNull(risultato.veicolo());
        verifyNoInteractions(autoRepository);
    }

    @Test
    void rifiutaUnTelaioConFormatoNonValidoAncheSeLaTargaCorrisponde() {
        Auto auto = auto(5L, "AB123CD", null);
        when(autoRepository.findByTargaIgnoreCase("AB123CD")).thenReturn(Optional.of(auto));

        var risultato = service.riconosci(snapshot("PARSING_XML", "VIN-ERRATO", "AB123CD"));

        assertEquals("DA_VERIFICARE", risultato.stato());
        assertNull(risultato.veicolo());
        verifyNoInteractions(autoRepository);
    }

    @Test
    void conservaIValoriOriginaliNelloSnapshotERegistraIlCollegamento() throws Exception {
        Auto auto = auto(8L, "AB123CD", "ZFA3120000J123456");
        var esito = new RiconoscimentoVeicoloService.EsitoRiconoscimento(
            auto, "ASSOCIATO_TELAIO", "Telaio esatto.");
        String aggiornato = service.aggiungiEsitoAlSnapshot(snapshot("PARSING_XML",
            "ZFA3120000J123456", "AB123CD"), esito);

        var root = new ObjectMapper().readTree(aggiornato);
        assertEquals("AB123CD", root.path("veicolo").path("targa").asText());
        assertEquals(8L, root.path("riconoscimentoVeicolo").path("veicoloId").asLong());
        assertEquals("ASSOCIATO_TELAIO", root.path("riconoscimentoVeicolo").path("stato").asText());
    }

    private String snapshot(String metodo, String telaio, String targa) {
        try {
            var root = new ObjectMapper().createObjectNode();
            root.put("metodoEstrazione", metodo);
            var veicolo = root.putObject("veicolo");
            if (telaio != null) veicolo.put("telaio", telaio);
            if (targa != null) veicolo.put("targa", targa);
            return new ObjectMapper().writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Auto auto(Long id, String targa, String telaio) {
        Auto auto = new Auto();
        auto.setId(id);
        auto.setMarca("Fiat");
        auto.setModello("Panda");
        auto.setTarga(targa);
        auto.setTelaio(telaio);
        auto.setDataAcquisto(LocalDate.of(2026, 1, 1));
        auto.setStato(Auto.StatoAuto.Disponibile);
        return auto;
    }
}
