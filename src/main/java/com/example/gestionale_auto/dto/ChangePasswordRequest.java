// ========================================
// FILE 5: ChangePasswordRequest.java
// Percorso: src/main/java/com/example/gestionale_auto/dto/ChangePasswordRequest.java
// ========================================
package com.example.gestionale_auto.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChangePasswordRequest {
    
    @NotBlank(message = "Password corrente è obbligatoria")
    private String currentPassword;
    
    @NotBlank(message = "Nuova password è obbligatoria")
    @Size(min = 6, message = "Password deve essere almeno 6 caratteri")
    private String newPassword;
}
