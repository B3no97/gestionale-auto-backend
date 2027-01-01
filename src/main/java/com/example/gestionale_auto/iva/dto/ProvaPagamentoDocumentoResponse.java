package com.example.gestionale_auto.iva.dto;
import java.time.Instant; import java.time.LocalDate;
public record ProvaPagamentoDocumentoResponse(Long id,Long documentoId,LocalDate dataPagamento,String riferimentoTransazione,String sha256Prova,String operatore,Instant creataIl) {}