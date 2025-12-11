// ========================================
// FILE 1: LoginRequest.java
// Percorso: src/main/java/com/example/gestionale_auto/dto/LoginRequest.java
// ========================================
package com.example.gestionale_auto.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginRequest {
    
    @NotBlank(message = "Username è obbligatorio")
    private String username;
    
    @NotBlank(message = "Password è obbligatoria")
    private String password;
}