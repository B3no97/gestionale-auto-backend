package com.example.gestionale_auto.contabilita.repository;

import com.example.gestionale_auto.contabilita.model.ContoContabile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ContoContabileRepository extends JpaRepository<ContoContabile, Long> {
    List<ContoContabile> findAllByOrderByCodiceAsc();
    Optional<ContoContabile> findByCodiceIgnoreCase(String codice);
    boolean existsByContoPadreId(Long contoPadreId);
}
