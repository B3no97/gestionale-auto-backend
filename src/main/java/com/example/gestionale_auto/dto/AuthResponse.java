// ========================================
// AuthResponse.java - VERSIONE SEMPLIFICATA (solo JWT)
// Percorso: src/main/java/com/example/gestionale_auto/dto/AuthResponse.java
// ========================================
package com.example.gestionale_auto.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AuthResponse {
    
    private String token;
    private String type = "Bearer";
    private Long id;
    private String username;
    private String email;
    private String nomeCompleto;
    private Long expiresIn; // Millisecondi di validità del token
    
    // Costruttore senza type (lo imposta automaticamente a "Bearer")
    public AuthResponse(String token, Long id, String username, 
                       String email, String nomeCompleto, Long expiresIn) {
        this.token = token;
        this.id = id;
        this.username = username;
        this.email = email;
        this.nomeCompleto = nomeCompleto;
        this.expiresIn = expiresIn;
    }
}