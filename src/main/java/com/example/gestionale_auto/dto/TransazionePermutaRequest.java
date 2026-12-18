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

// ========== REQUEST DTO ==========
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TransazionePermutaRequest {

    @NotNull(message = "Auto venduta ID è obbligatorio")
    private Long autoVendutaId;

    @NotNull(message = "Auto ricevuta ID è obbligatorio")
    private Long autoRicevutaId;

    @NotNull(message = "Movimento vendita ID è obbligatorio")
    private Long movimentoVenditaId;

    @NotNull(message = "Data transazione è obbligatoria")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dataTransazione;

    @NotNull(message = "Prezzo vendita è obbligatorio")
    @Positive(message = "Il prezzo deve essere positivo")
    private BigDecimal prezzoVendita;
}