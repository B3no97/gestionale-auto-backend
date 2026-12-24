package com.example.gestionale_auto.service;

import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.model.AutoVetrina;
import com.example.gestionale_auto.model.AutoVetrinaImmagine;
import com.example.gestionale_auto.repository.AutoRepository;
import com.example.gestionale_auto.repository.AutoVetrinaImmagineRepository;
import com.example.gestionale_auto.repository.AutoVetrinaRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AutoVetrinaSalvataggioTest {

    @Mock private AutoVetrinaRepository vetrinaRepository;
    @Mock private AutoVetrinaImmagineRepository immagineRepository;
    @Mock private AutoRepository autoRepository;
    @Mock private SupabaseStorageService storageService;
    @Mock private RipubblicazioneSitoService ripubblicazioneSito;
    @InjectMocks private AutoVetrinaService service;

    @Test
    void modificareUnAnnuncioSospesoNonLoRipubblica() {
        AutoVetrina sospesa = new AutoVetrina();
        sospesa.setPubblicata(false);
        when(autoRepository.findById(1L)).thenReturn(Optional.of(new Auto()));
        when(vetrinaRepository.findById(1L)).thenReturn(Optional.of(sospesa));

        service.saveVetrinaData(1L, "testo", BigDecimal.TEN, "a.jpg", null);

        assertFalse(sospesa.getPubblicata());
    }

    @Test
    void galleriaSalvataInsiemeAiDatiEFotoRimosseEliminate() throws Exception {
        AutoVetrina vetrina = new AutoVetrina();
        vetrina.setImmaginePrincipale("x/vecchia.jpg");
        AutoVetrinaImmagine vecchia = new AutoVetrinaImmagine();
        vecchia.setUrlImmagine("x/vecchia.jpg");
        when(autoRepository.findById(1L)).thenReturn(Optional.of(new Auto()));
        when(vetrinaRepository.findById(1L)).thenReturn(Optional.of(vetrina));
        when(immagineRepository.findByAutoVetrinaAutoIdOrderByOrdineAsc(1L)).thenReturn(List.of(vecchia));

        service.saveVetrinaData(1L, "testo", BigDecimal.TEN, null, null, List.of("x/b.jpg", "x/c.jpg"));

        assertEquals("x/b.jpg", vetrina.getImmaginePrincipale());
        assertEquals(2, vetrina.getImmagini().size());
        verify(storageService).deleteFile("x/vecchia.jpg");
        verifyNoMoreInteractions(storageService);
    }

    @Test
    void datiNonValidiRifiutatiPrimaDiToccareIlDatabase() {
        assertThrows(IllegalArgumentException.class,
            () -> service.saveVetrinaData(1L, "testo", BigDecimal.ZERO, null, null));
        assertThrows(IllegalArgumentException.class,
            () -> service.saveVetrinaData(1L, "x".repeat(2001), BigDecimal.TEN, null, null));
        assertThrows(IllegalArgumentException.class,
            () -> service.saveVetrinaData(1L, "testo", BigDecimal.TEN, null, null, List.of()));
        verifyNoInteractions(vetrinaRepository, autoRepository);
    }
}
