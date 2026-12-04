package com.sigesmed.api.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record RestablecerRequest(@NotBlank String token,
        @NotBlank @Pattern(
                regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,18}$",
                message = "La contraseña debe tener entre 8 y 18 caracteres e incluir al menos una letra y un número") String nuevaClave) { }
