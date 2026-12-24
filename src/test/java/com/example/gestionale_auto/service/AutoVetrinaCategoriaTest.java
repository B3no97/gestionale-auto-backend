package com.example.gestionale_auto.service;

import com.example.gestionale_auto.dto.AutoVetrinaDTO;
import com.example.gestionale_auto.dto.ImmagineGalleriaRequest;
import com.example.gestionale_auto.dto.SaveVetrinaRequest;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.model.AutoVetrina;
import com.example.gestionale_auto.model.Categoria;
import com.example.gestionale_auto.repository.AutoRepository;
import com.example.gestionale_auto.repository.AutoVetrinaImmagineRepository;
import com.example.gestionale_auto.repository.AutoVetrinaRepository;
import com.example.gestionale_auto.repository.MovimentoRepository;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Test unitari (senza database) della gestione categoria negli annunci di vetrina. */
@ExtendWith(MockitoExtension.class)
class AutoVetrinaCategoriaTest {

    @Mock private AutoVetrinaRepository vetrinaRepository;
    @Mock private AutoVetrinaImmagineRepository immagineRepository;
    @Mock private AutoRepository autoRepository;
    @Mock private MovimentoRepository movimentoRepository;
    @Mock private SupabaseStorageService storageService;
    @Mock private RipubblicazioneSitoService ripubblicazioneSito;

    private AutoVetrinaService service;

    @BeforeEach
    void setUp() {
        service = new AutoVetrinaService(vetrinaRepository, immagineRepository, autoRepository, movimentoRepository, storageService, ripubblicazioneSito);
    }

    private Auto auto(long id) {
        Auto a = new Auto();
        a.setId(id);
        a.setMarca("Fiat");
        a.setModello("Panda");
        return a;
    }

    private AutoVetrina salva(Long autoId, Optional<AutoVetrina> esistente, Categoria categoria) {
        when(autoRepository.findById(autoId)).thenReturn(Optional.of(auto(autoId)));
        when(vetrinaRepository.findByIdWithImmagini(autoId)).thenReturn(esistente);
        when(immagineRepository.findByAutoVetrinaAutoIdOrderByOrdineAsc(autoId)).thenReturn(List.of());
        String url = "https://x/storage/v1/object/public/auto-images/auto-vetrina/" + autoId + "/a.jpg";
        when(storageService.isManagedPublicUrlForAuto(url, autoId)).thenReturn(true);

        service.saveVetrinaCompleta(autoId, "descrizione", new BigDecimal("1000"), url, categoria,
            List.of(new ImmagineGalleriaRequest(autoId, url, 0)));

        ArgumentCaptor<AutoVetrina> captor = ArgumentCaptor.forClass(AutoVetrina.class);
        verify(vetrinaRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void nuovoAnnuncioSenzaCategoriaEAuto() {
        assertEquals(Categoria.AUTO, salva(1L, Optional.empty(), null).getCategoria());
    }

    @Test
    void nuovoAnnuncioConCategoriaEsplicita() {
        assertEquals(Categoria.MOTO, salva(2L, Optional.empty(), Categoria.MOTO).getCategoria());
    }

    @Test
    void modificaSenzaCategoriaMantieneQuellaEsistente() {
        AutoVetrina esistente = new AutoVetrina();
        esistente.setCategoria(Categoria.CERCHI_IN_LEGA);

        assertEquals(Categoria.CERCHI_IN_LEGA, salva(3L, Optional.of(esistente), null).getCategoria());
    }

    @Test
    void modificaConCategoriaLaCambia() {
        AutoVetrina esistente = new AutoVetrina();

        assertEquals(Categoria.ALTRO, salva(4L, Optional.of(esistente), Categoria.ALTRO).getCategoria());
    }

    @Test
    void dtoEspoNeLaCategoriaEDefaultAuto() {
        AutoVetrina vetrina = new AutoVetrina();
        vetrina.setAuto(auto(5L));
        vetrina.setCategoria(Categoria.MOTO);
        assertEquals(Categoria.MOTO, AutoVetrinaDTO.fromEntity(vetrina).getCategoria());

        // Annunci letti da righe senza categoria (non dovrebbe accadere, ma la risposta resta valida)
        vetrina.setCategoria(null);
        assertEquals(Categoria.AUTO, AutoVetrinaDTO.fromEntity(vetrina).getCategoria());
    }

    @Test
    void richiestaJsonAccettaCategoriaValidaOmessaEMaiuscoleMinuscole() throws Exception {
        // Stessa opzione di application.properties: spring.jackson.mapper.accept-case-insensitive-enums
        ObjectMapper mapper = JsonMapper.builder().enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS).build();

        assertEquals(Categoria.CERCHI_IN_LEGA,
            mapper.readValue("{\"autoId\":1,\"categoria\":\"CERCHI_IN_LEGA\"}", SaveVetrinaRequest.class).getCategoria());
        assertEquals(Categoria.MOTO,
            mapper.readValue("{\"autoId\":1,\"categoria\":\"moto\"}", SaveVetrinaRequest.class).getCategoria());
        assertNull(mapper.readValue("{\"autoId\":1}", SaveVetrinaRequest.class).getCategoria());
    }

    @Test
    void richiestaJsonRifiutaCategoriaSconosciuta() {
        ObjectMapper mapper = JsonMapper.builder().enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS).build();

        assertThrows(JsonMappingException.class,
            () -> mapper.readValue("{\"autoId\":1,\"categoria\":\"BICICLETTE\"}", SaveVetrinaRequest.class));
    }
}
