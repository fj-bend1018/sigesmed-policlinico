package com.sigesmed.api.dto.pago;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record PagoWalletRequest(
        @NotNull @Positive Long citaId,
        String celular,
        String codigoOperacion) {
    public boolean celularValido() {
        return celular != null && celular.matches("^9[0-9]{8}$");
    }

    public boolean codigoOperacionValido() {
        return codigoOperacion != null && codigoOperacion.matches("^[0-9]{6}$");
    }
}
