// ========================================
// FILE 3: AuthResponse.java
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
    private String refreshToken;
    private String type = "Bearer";
    private Long id;
    private String username;
    private String email;
    private String nomeCompleto;
    private Long expiresIn;
    
    // Costruttore senza type (lo imposta automaticamente a "Bearer")
    public AuthResponse(String token, String refreshToken, Long id, 
                       String username, String email, String nomeCompleto, 
                       Long expiresIn) {
        this.token = token;
        this.refreshToken = refreshToken;
        this.id = id;
        this.username = username;
        this.email = email;
        this.nomeCompleto = nomeCompleto;
        this.expiresIn = expiresIn;
    }
}