package com.example.gestionale_auto.amministrazione.repository;

import com.example.gestionale_auto.amministrazione.model.AllegatoAmministrativo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AllegatoAmministrativoRepository extends JpaRepository<AllegatoAmministrativo, Long> {
    List<AllegatoAmministrativo> findAllByDocumentoIdOrderByCaricatoIlDesc(Long documentoId);
}
