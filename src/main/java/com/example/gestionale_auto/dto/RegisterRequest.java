// ========================================
// FILE 2: RegisterRequest.java
// Percorso: src/main/java/com/example/gestionale_auto/dto/RegisterRequest.java
// ========================================
package com.example.gestionale_auto.dto;

import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RegisterRequest {
    
    @NotBlank(message = "Username è obbligatorio")
    @Size(min = 3, max = 50, message = "Username deve essere tra 3 e 50 caratteri")
    private String username;
    
    @NotBlank(message = "Email è obbligatoria")
    @Email(message = "Email non valida")
    private String email;
    
    @NotBlank(message = "Password è obbligatoria")
    @Size(min = 6, message = "Password deve essere almeno 6 caratteri")
    private String password;
    
    @NotBlank(message = "Nome completo è obbligatorio")
    private String nomeCompleto;
}