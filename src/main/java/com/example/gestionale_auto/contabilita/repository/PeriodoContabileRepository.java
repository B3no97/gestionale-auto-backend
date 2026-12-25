package com.example.gestionale_auto.contabilita.repository;

import com.example.gestionale_auto.contabilita.model.PeriodoContabile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PeriodoContabileRepository extends JpaRepository<PeriodoContabile, Long> {
    List<PeriodoContabile> findAllByOrderByDataInizioDesc();
    Optional<PeriodoContabile> findByAnno(Integer anno);
    boolean existsByDataInizioLessThanEqualAndDataFineGreaterThanEqual(LocalDate fineRichiesta, LocalDate inizioRichiesta);
    Optional<PeriodoContabile> findFirstByDataInizioLessThanEqualAndDataFineGreaterThanEqual(LocalDate dataInizio, LocalDate dataFine);
}
