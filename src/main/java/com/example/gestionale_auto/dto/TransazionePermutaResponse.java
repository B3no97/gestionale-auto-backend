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

// ========== RESPONSE DTO (Base) ==========
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TransazionePermutaResponse {

    private Long id;
    private Long autoVendutaId;
    private Long autoRicevutaId;
    private Long movimentoVenditaId;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dataTransazione;

    private BigDecimal prezzoVendita;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime createdAt;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime updatedAt;
}