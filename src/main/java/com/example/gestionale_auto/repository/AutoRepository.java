// ============================================
// 2. Repository - AutoRepository.java
// ============================================
package com.example.gestionale_auto.repository;

import com.example.gestionale_auto.model.Auto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.math.BigDecimal;

@Repository
public interface AutoRepository extends JpaRepository<Auto, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Auto a WHERE a.id = :id")
    Optional<Auto> findByIdForUpdate(@Param("id") Long id);

    // Find by targa
    Optional<Auto> findByTarga(String targa);

    Optional<Auto> findByNumeroTelaioIgnoreCase(String numeroTelaio);

    Optional<Auto> findByTargaIgnoreCase(String targa);

    List<Auto> findByMarcaIgnoreCaseAndModelloIgnoreCase(String marca, String modello);

    // Find by stato
    List<Auto> findByStato(Auto.StatoAuto stato);

    // Find by date range
    List<Auto> findByDataAcquistoBetween(LocalDate start, LocalDate end);

    // Count by stato
    @Query("SELECT COUNT(a) FROM Auto a WHERE a.stato = :stato")
    Long countByStato(@Param("stato") Auto.StatoAuto stato);


    // Check if targa exists
    boolean existsByTarga(String targa);

    // Find auto ferme (più di 90 giorni)
    @Query("SELECT a FROM Auto a WHERE a.stato = com.example.gestionale_auto.model.Auto.StatoAuto.Disponibile AND a.dataAcquisto < :dataLimite")
    List<Auto> findAutoFerme(@Param("dataLimite") LocalDate dataLimite);
}