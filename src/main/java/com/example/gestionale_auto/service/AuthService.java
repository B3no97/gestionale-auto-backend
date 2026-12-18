package com.example.gestionale_auto.service;

import com.example.gestionale_auto.dto.*;
import com.example.gestionale_auto.model.User;
import com.example.gestionale_auto.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;

    /**
     * ✅ REGISTRAZIONE (semplificata - solo JWT)
     */
    @Transactional
    public AuthResponse register(RegisterRequest request) {
        
        if (userRepository.existsByUsername(request.getUsername())) {
            throw new RuntimeException("Username già in uso");
        }

        if (userRepository.existsByEmail(request.getEmail())) {
            throw new RuntimeException("Email già in uso");
        }

        User user = new User();
        user.setUsername(request.getUsername());
        user.setEmail(request.getEmail());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setNomeCompleto(request.getNomeCompleto());
        user.setEnabled(true);
        user.setAccountNonExpired(true);
        user.setAccountNonLocked(true);
        user.setCredentialsNonExpired(true);

        User savedUser = userRepository.save(user);
        
        log.info("Nuovo utente registrato: {}", savedUser.getUsername());

        String token = jwtService.generateToken(savedUser);

        return new AuthResponse(
            token,
            savedUser.getId(),
            savedUser.getUsername(),
            savedUser.getEmail(),
            savedUser.getNomeCompleto(),
            jwtService.getExpirationTime()
        );
    }

    /**
     * ✅ LOGIN (semplificato - solo JWT)
     */
    @Transactional
    public AuthResponse login(LoginRequest request) {
        
        Authentication authentication = authenticationManager.authenticate(
            new UsernamePasswordAuthenticationToken(
                request.getUsername(),
                request.getPassword()
            )
        );

        SecurityContextHolder.getContext().setAuthentication(authentication);

        User user = userRepository.findByUsername(request.getUsername())
            .orElseThrow(() -> new RuntimeException("Utente non trovato"));

        user.setLastLoginAt(LocalDateTime.now());
        userRepository.save(user);

        log.info("Utente autenticato: {}", user.getUsername());

        String token = jwtService.generateToken(user);

        return new AuthResponse(
            token,
            user.getId(),
            user.getUsername(),
            user.getEmail(),
            user.getNomeCompleto(),
            jwtService.getExpirationTime()
        );
    }

    /**
     * ✅ CAMBIO PASSWORD
     */
    @Transactional
    public void changePassword(String username, ChangePasswordRequest request) {
        
        User user = userRepository.findByUsername(username)
            .orElseThrow(() -> new RuntimeException("Utente non trovato"));

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
            throw new RuntimeException("Password corrente non corretta");
        }

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);

        log.info("Password cambiata per utente: {}", username);
    }

    /**
     * ✅ GET CURRENT USER
     */
    public UserResponse getCurrentUser(String username) {
        User user = userRepository.findByUsername(username)
            .orElseThrow(() -> new RuntimeException("Utente non trovato"));

        return new UserResponse(
            user.getId(),
            user.getUsername(),
            user.getEmail(),
            user.getNomeCompleto(),
            user.getEnabled(),
            user.getLastLoginAt()
        );
    }
    
    /**
     * ✅ GET ALL USERS
     */
    public List<UserResponse> getAllUsers() {
        return userRepository.findAll().stream()
            .map(user -> new UserResponse(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getNomeCompleto(),
                user.getEnabled(),
                user.getLastLoginAt()
            ))
            .collect(Collectors.toList());
    }
}