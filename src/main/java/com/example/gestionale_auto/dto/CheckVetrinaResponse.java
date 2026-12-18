// ========================================
// FILE 3: CheckVetrinaResponse.java - GIÀ CORRETTO
// Path: src/main/java/com/example/gestionale_auto/dto/CheckVetrinaResponse.java
// ========================================
package com.example.gestionale_auto.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO per verificare se un'auto ha una vetrina
 * ✅ Già corretto (camelCase)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CheckVetrinaResponse {
    private boolean hasVetrina;
}