package com.example.gestionale_auto.iva.repository;
import com.example.gestionale_auto.iva.model.ProvaPagamentoDocumento; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface ProvaPagamentoDocumentoRepository extends JpaRepository<ProvaPagamentoDocumento,Long>{
 List<ProvaPagamentoDocumento> findAllByDocumentoIdOrderByDataPagamentoDescIdDesc(Long documentoId);
 boolean existsByDocumentoId(Long documentoId);
}