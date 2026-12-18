// ========================================
// FILE 6: UserResponse.java
// Percorso: src/main/java/com/example/gestionale_auto/dto/UserResponse.java
// ========================================
package com.example.gestionale_auto.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserResponse {
    
    private Long id;
    private String username;
    private String email;
    private String nomeCompleto;
    private Boolean enabled;
    private LocalDateTime lastLoginAt;
}