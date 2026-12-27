package com.example.gestionale_auto.tesoreria.repository;
import com.example.gestionale_auto.tesoreria.model.MovimentoFinanziario;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
public interface MovimentoFinanziarioRepository extends JpaRepository<MovimentoFinanziario, Long> {
 @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select m from MovimentoFinanziario m where m.id = :id") Optional<MovimentoFinanziario> findByIdForUpdate(@Param("id") Long id);
}
