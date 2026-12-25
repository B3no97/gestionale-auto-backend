package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.ConfigurazioneIvaVersione;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ConfigurazioneIvaVersioneRepository extends JpaRepository<ConfigurazioneIvaVersione, Long> {
    Optional<ConfigurazioneIvaVersione> findByValidaDal(LocalDate validaDal);

    Optional<ConfigurazioneIvaVersione> findFirstByValidaDalLessThanEqualOrderByValidaDalDesc(LocalDate data);

    Optional<ConfigurazioneIvaVersione> findFirstByOrderByValidaDalDesc();

    boolean existsByValidaDalBetween(LocalDate dal, LocalDate al);

    List<ConfigurazioneIvaVersione> findAllByOrderByValidaDalDesc();
}
