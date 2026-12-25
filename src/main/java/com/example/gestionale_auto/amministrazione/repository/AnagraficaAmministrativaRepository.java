package com.example.gestionale_auto.amministrazione.repository;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AnagraficaAmministrativaRepository extends JpaRepository<AnagraficaAmministrativa, Long> {
    List<AnagraficaAmministrativa> findAllByOrderByDenominazioneAsc();
}
