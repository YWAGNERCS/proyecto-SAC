package com.bomerp.cobranza.resumen;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/cobranza/ventas")
public class ResumenEconomicoController {
    private final ResumenEconomicoService resumen;
    public ResumenEconomicoController(ResumenEconomicoService resumen) {this.resumen=resumen;}
    @GetMapping("/{id}/resumen-economico")
    public ResumenEconomicoService.Resumen obtener(@PathVariable Long id) {return resumen.deVenta(id);}
}
