package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.CalcoloMargineIva;
import com.example.gestionale_auto.iva.model.StatoCalcoloMargineIva;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface CalcoloMargineIvaRepository extends JpaRepository<CalcoloMargineIva, Long> {
    @EntityGraph(attributePaths = {"righe", "operazioni"})
    List<CalcoloMargineIva> findAllByOrderByDataInizioDesc();

    @EntityGraph(attributePaths = {"righe", "operazioni"})
    Optional<CalcoloMargineIva> findWithRowsById(Long id);

    Optional<CalcoloMargineIva> findByDataInizioAndDataFine(LocalDate dataInizio, LocalDate dataFine);

    boolean existsByDataInizioAfterAndStato(LocalDate dataInizio, StatoCalcoloMargineIva stato);

    boolean existsByDataFineBeforeAndStato(LocalDate dataFine, StatoCalcoloMargineIva stato);

    boolean existsByDataInizioLessThanEqualAndDataFineGreaterThanEqualAndStato(
        LocalDate data, LocalDate dataFine, StatoCalcoloMargineIva stato);

    boolean existsByOperazioniIdAndStato(Long operazioneId, StatoCalcoloMargineIva stato);

    Optional<CalcoloMargineIva> findFirstByDataFineBeforeAndStatoOrderByDataFineDesc(
        LocalDate dataFine, StatoCalcoloMargineIva stato);
}
