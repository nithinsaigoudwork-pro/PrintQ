package com.printq.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public final class AuthDtos {

    private AuthDtos() {}

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 100) String password,
            @NotBlank @Size(min = 2, max = 120) String shopName,
            @NotBlank
            @Pattern(regexp = "^[a-z0-9][a-z0-9-]{1,58}[a-z0-9]$",
                    message = "Slug must be 3-60 lowercase letters, numbers, or hyphens")
            String slug
    ) {}

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {}

    public record AuthResponse(
            String token,
            UUID shopId,
            String shopName,
            String slug,
            String email
    ) {}
}
