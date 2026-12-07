package com.bomerp.ventas.venta.controller;

import com.bomerp.ventas.venta.service.VentaService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/ventas/directa/resumen")
public class VentaPreviaController {
    private final VentaService servicio;
    public VentaPreviaController(VentaService servicio) { this.servicio = servicio; }

    @PostMapping
    public VentaService.ResumenVentaPrevia resumen(@Valid @RequestBody VentaController.VentaDirectaRequest solicitud) {
        return servicio.resumenDirecta(solicitud.clienteId(), solicitud.items(), solicitud.moneda(),
                solicitud.tipoCambio(), solicitud.fechaVenta());
    }
}
