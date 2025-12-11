// ========================================
// FILE 4: RefreshTokenRequest.java
// Percorso: src/main/java/com/example/gestionale_auto/dto/RefreshTokenRequest.java
// ========================================
package com.example.gestionale_auto.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RefreshTokenRequest {
    
    @NotBlank(message = "Refresh token è obbligatorio")
    private String refreshToken;
}