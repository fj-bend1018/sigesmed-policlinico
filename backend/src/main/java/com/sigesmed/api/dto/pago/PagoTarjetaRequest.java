package com.sigesmed.api.dto.pago;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record PagoTarjetaRequest(
        @NotNull @Positive Long citaId,
        @NotBlank @Size(max = 120) String token,
        @NotBlank @Size(max = 50) String paymentMethodId,
        @Min(1) @Max(12) int cuotas) { }
