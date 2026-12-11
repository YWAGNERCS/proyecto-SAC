package com.bomerp.ventas.tributos;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import java.util.List;

@RestController @RequestMapping("/api/v1/admin/configuracion/detracciones")
public class TasasDetraccionController {
    private final TasasDetraccionService service;
    public TasasDetraccionController(TasasDetraccionService service){this.service=service;}
    @GetMapping public List<TasasDetraccionService.TasaDTO> listar(){return service.listar();}
    @PutMapping public List<TasasDetraccionService.TasaDTO> guardar(@RequestBody List<TasasDetraccionService.Cambio> cambios,
            @AuthenticationPrincipal Jwt jwt){return service.guardar(cambios,jwt.getClaimAsString("preferred_username"));}
}
