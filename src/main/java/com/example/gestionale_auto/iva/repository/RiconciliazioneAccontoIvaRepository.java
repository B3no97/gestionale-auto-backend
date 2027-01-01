package com.example.gestionale_auto.iva.repository;
import com.example.gestionale_auto.iva.model.RiconciliazioneAccontoIva;
import org.springframework.data.jpa.repository.JpaRepository; import org.springframework.data.jpa.repository.Query; import org.springframework.data.repository.query.Param;
import java.math.BigDecimal; import java.util.Optional;
public interface RiconciliazioneAccontoIvaRepository extends JpaRepository<RiconciliazioneAccontoIva,Long>{
 @Query("select coalesce(sum(r.imponibileAllocato),0) from RiconciliazioneAccontoIva r where r.rigaAccontoId=:id")
 BigDecimal sommaImponibileAcconto(@Param("id") Long id);
 @Query("select coalesce(sum(r.impostaAllocata),0) from RiconciliazioneAccontoIva r where r.rigaAccontoId=:id")
 BigDecimal sommaImpostaAcconto(@Param("id") Long id);
 Optional<RiconciliazioneAccontoIva> findByHashOperazione(String hashOperazione);
 boolean existsByRigaAccontoIdAndRigaFinaleId(Long rigaAccontoId,Long rigaFinaleId);
}