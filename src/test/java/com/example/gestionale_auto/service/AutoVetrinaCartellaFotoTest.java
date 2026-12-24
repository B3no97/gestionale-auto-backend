package com.example.gestionale_auto.service;

import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import com.example.gestionale_auto.repository.AutoVetrinaImmagineRepository;
import com.example.gestionale_auto.repository.AutoVetrinaRepository;
import org.junit.jupiter.api.Test;
import com.example.gestionale_auto.exception.NotFoundException;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Optional;

import static org.mockito.Mockito.*;

/** Le foto vanno nella cartella "id-marca-modello-anno". */
@ExtendWith(MockitoExtension.class)
class AutoVetrinaCartellaFotoTest {

    @Mock private AutoVetrinaRepository vetrinaRepository;
    @Mock private AutoVetrinaImmagineRepository immagineRepository;
    @Mock private AutoRepository autoRepository;
    @Mock private SupabaseStorageService storageService;
    @Mock private RipubblicazioneSitoService ripubblicazioneSito;
    @InjectMocks private AutoVetrinaService service;

    @Test
    void usaIdMarcaModelloEAnno() throws Exception {
        Auto auto = new Auto();
        auto.setMarca("JEEP");
        auto.setModello("Compass");
        auto.setAnnoImmatricolazione(2018);
        when(autoRepository.findById(20L)).thenReturn(Optional.of(auto));
        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[]{1});

        service.uploadSingleImage(20L, file, 0);

        verify(storageService).uploadFile(20L, "20-jeep-compass-2018", file, 0);
    }

    @Test
    void rifiutaUploadSeAutoNonEsiste() {
        when(autoRepository.findById(5L)).thenReturn(Optional.empty());
        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[]{1});

        org.junit.jupiter.api.Assertions.assertThrows(
            NotFoundException.class,
            () -> service.uploadSingleImage(5L, file, 0)
        );

        verifyNoInteractions(storageService);
    }
}
