/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.example.gestionale_auto.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import com.fasterxml.jackson.annotation.JsonFormat;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

// ========== RESPONSE DTO COMPLETA (con dettagli auto) ==========
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TransazionePermutaCompletaResponse {

    private Long id;
    
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dataTransazione;
    
    private BigDecimal prezzoVendita;
    private Long movimentoVenditaId;

    // Auto venduta
    private Long autoVendutaId;
    private String autoVendutaMarca;
    private String autoVendutaModello;
    private String autoVendutaTarga;
    private String autoVendutaStato;
    private Integer autoVendutaAnno;

    // Auto ricevuta
    private Long autoRicevutaId;
    private String autoRicevutaMarca;
    private String autoRicevutaModello;
    private String autoRicevutaTarga;
    private String autoRicevutaStato;
    private Integer autoRicevutaAnno;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime createdAt;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime updatedAt;
}
