package com.example.gestionale_auto.tesoreria.repository;
import com.example.gestionale_auto.tesoreria.model.PartitaContabile;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
public interface PartitaContabileRepository extends JpaRepository<PartitaContabile, Long> {
 @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select p from PartitaContabile p where p.id = :id") Optional<PartitaContabile> findByIdForUpdate(@Param("id") Long id);
}
