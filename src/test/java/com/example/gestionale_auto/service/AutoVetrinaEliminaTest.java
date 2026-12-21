package com.example.gestionale_auto.service;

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

import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.*;

/** L'eliminazione dell'annuncio deve cancellare dallo storage ogni foto registrata, una sola volta. */
@ExtendWith(MockitoExtension.class)
class AutoVetrinaEliminaTest {

    @Mock private AutoVetrinaRepository vetrinaRepository;
    @Mock private AutoVetrinaImmagineRepository immagineRepository;
    @Mock private AutoRepository autoRepository;
    @Mock private SupabaseStorageService storageService;
    @Mock private RipubblicazioneSitoService ripubblicazioneSito;
    @InjectMocks private AutoVetrinaService service;

    @Test
    void eliminaGliUrlSalvatiSenzaDoppioni() throws Exception {
        AutoVetrinaImmagine prima = new AutoVetrinaImmagine();
        prima.setUrlImmagine("https://x/storage/v1/object/public/auto-images/auto-vetrina/7/a.jpg");
        AutoVetrinaImmagine seconda = new AutoVetrinaImmagine();
        seconda.setUrlImmagine("https://x/storage/v1/object/public/auto-images/7/b.jpg");
        AutoVetrina vetrina = new AutoVetrina();
        vetrina.setImmaginePrincipale(prima.getUrlImmagine());

        when(vetrinaRepository.existsByAutoId(7L)).thenReturn(true);
        when(immagineRepository.findByAutoVetrinaAutoIdOrderByOrdineAsc(7L)).thenReturn(List.of(prima, seconda));
        when(vetrinaRepository.findById(7L)).thenReturn(Optional.of(vetrina));

        service.delete(7L);

        verify(storageService).deleteFile(prima.getUrlImmagine());
        verify(storageService).deleteFile(seconda.getUrlImmagine());
        verifyNoMoreInteractions(storageService);
        verify(vetrinaRepository).deleteByAutoId(7L);
    }
}
