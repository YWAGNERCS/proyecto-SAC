package com.bomerp.reportes.mensual;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import java.util.List;

@RestController @RequestMapping("/api/v1/admin/reportes/cierre-mensual/revision")
public class RevisionMensualController {
    private final RevisionMensualService servicio;
    public RevisionMensualController(RevisionMensualService servicio){this.servicio=servicio;}
    @GetMapping("/documentos") public List<RevisionMensualService.Documento> documentos(@RequestParam String origen){return servicio.documentos(origen);}
    @PutMapping("/documentos/{clave}") public RevisionMensualService.Documento guardar(@PathVariable String clave,
            @RequestBody RevisionMensualService.Revision pedido,@AuthenticationPrincipal Jwt jwt){return servicio.guardar(clave,pedido,jwt.getClaimAsString("preferred_username"));}
    @GetMapping("/saldos/{periodo}") public RevisionMensualService.Saldo saldo(@PathVariable String periodo){return servicio.saldo(periodo);}
    @PutMapping("/saldos/{periodo}") public RevisionMensualService.Saldo guardarSaldo(@PathVariable String periodo,
            @RequestBody RevisionMensualService.Saldo pedido,@AuthenticationPrincipal Jwt jwt){return servicio.guardarSaldo(periodo,pedido,jwt.getClaimAsString("preferred_username"));}
}
