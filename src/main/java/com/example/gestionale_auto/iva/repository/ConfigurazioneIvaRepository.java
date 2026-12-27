package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.ConfigurazioneIva;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface ConfigurazioneIvaRepository extends JpaRepository<ConfigurazioneIva, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ConfigurazioneIva c where c.id = :id")
    Optional<ConfigurazioneIva> findByIdForUpdate(@Param("id") Long id);
}
