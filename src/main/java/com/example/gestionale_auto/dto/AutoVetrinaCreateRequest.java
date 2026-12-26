// ========================================
// FILE 4: AutoVetrinaCreateRequest.java - VERSIONE CORRETTA
// Path: src/main/java/com/example/gestionale_auto/dto/AutoVetrinaCreateRequest.java
// ========================================
package com.example.gestionale_auto.dto;

import com.example.gestionale_auto.model.Categoria;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.math.BigDecimal;

/**
 * DTO per creare/aggiornare vetrina (con upload multipart o JSON)
 * ✅ Mantiene validazioni Jakarta
 * ✅ Usa @JsonProperty per compatibilità con Angular (camelCase)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AutoVetrinaCreateRequest {
    
    @NotNull(message = "L'ID dell'auto è obbligatorio")
    @JsonProperty("autoId")
    private Long autoId;
    
    @NotBlank(message = "La descrizione è obbligatoria")
    @Size(max = 2000, message = "La descrizione non può superare i 2000 caratteri")
    @JsonProperty("descrizione")
    private String descrizione;
    
    @NotNull(message = "Il prezzo di vendita è obbligatorio")
    @DecimalMin(value = "0.01", message = "Il prezzo deve essere maggiore di zero")
    @JsonProperty("prezzoVendita")
    private BigDecimal prezzoVendita;
    
    @Size(max = 500, message = "URL immagine principale troppo lungo")
    @JsonProperty("immaginePrincipale")
    private String immaginePrincipale;
    
    @JsonProperty("pubblicata")
    private Boolean pubblicata = true;

    @JsonProperty("categoria")
    private Categoria categoria;
}