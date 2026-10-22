package com.pm.identityservice.controller;

import com.pm.identityservice.dto.AuthResponseDTO;
import com.pm.identityservice.dto.LoginRequestDTO;
import com.pm.identityservice.dto.RegisterRequestDTO;
import com.pm.identityservice.dto.UserResponseDTO;
import com.pm.identityservice.service.IdentityService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api")
public class AuthController {
    private final IdentityService identityService;

    public AuthController(IdentityService identityService) {
        this.identityService = identityService;
    }

    @PostMapping("/auth/register")
    public ResponseEntity<AuthResponseDTO> register(@Valid @RequestBody RegisterRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(identityService.register(request));
    }

    @PostMapping("/auth/login")
    public AuthResponseDTO login(@Valid @RequestBody LoginRequestDTO request) {
        return identityService.login(request);
    }

    @GetMapping("/auth/me")
    // The gateway verifies the token and sets X-User-Id (AUTH-11).
    public UserResponseDTO me(@RequestHeader(name = "X-User-Id", required = false) UUID userId) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        return identityService.getCurrentUser(userId);
    }
}
