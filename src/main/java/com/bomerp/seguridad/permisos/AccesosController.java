package com.bomerp.seguridad.permisos;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/accesos")
public class AccesosController {
    private final AccesosService accesos;
    public AccesosController(AccesosService accesos) { this.accesos = accesos; }

    @GetMapping
    public List<AccesosService.Cuenta> listar(@AuthenticationPrincipal Jwt jwt) {
        return accesos.listar(jwt.getSubject(), jwt.getClaimAsString("sid"));
    }

    @DeleteMapping("/usuarios/{usuarioId}/sesiones/{sesionId}")
    public AccesosService.Cierre cerrar(@PathVariable String usuarioId, @PathVariable String sesionId,
                                       @AuthenticationPrincipal Jwt jwt) {
        return accesos.cerrar(usuarioId, sesionId, jwt.getSubject(), jwt.getClaimAsString("sid"));
    }
}
