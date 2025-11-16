/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.example.gestionale_auto.dto;

import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AutoVetrinaCreateRequest {

    @NotNull(message = "L'ID dell'auto è obbligatorio")
    private Long autoId;

    @NotBlank(message = "La descrizione è obbligatoria")
    @Size(max = 2000, message = "La descrizione non può superare i 2000 caratteri")
    private String descrizione;

    @NotNull(message = "Il prezzo di vendita è obbligatorio")
    @DecimalMin(value = "0.01", message = "Il prezzo deve essere maggiore di zero")
    private BigDecimal prezzoVendita;

    @Size(max = 500, message = "URL immagine principale troppo lungo")
    private String immaginePrincipale;

    private Boolean pubblicata = true;
}
