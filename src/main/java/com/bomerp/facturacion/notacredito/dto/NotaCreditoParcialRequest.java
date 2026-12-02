package com.bomerp.facturacion.notacredito.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public record NotaCreditoParcialRequest(
        @NotNull java.util.UUID solicitudId,
        @NotBlank @Size(min = 5, max = 250) String motivo,
        @NotEmpty @Size(max = 100) List<@NotNull @Valid Linea> lineas) {
    public record Linea(@NotNull Long detalleVentaId, @Min(1) int cantidad, boolean reingresarStock) {}
}
