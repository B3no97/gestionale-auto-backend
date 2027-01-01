package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.IvaRiconciliazioneAnnuale;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface IvaRiconciliazioneAnnualeRepository extends JpaRepository<IvaRiconciliazioneAnnuale, Long> {
    Optional<IvaRiconciliazioneAnnuale> findByAnno(Integer anno);
}
