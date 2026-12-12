package com.bomerp.cobranza.recordatorio;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController @RequestMapping("/api/v1/admin/cobranza/ventas/{ventaId}/recordatorio")
public class RecordatorioCobranzaController {
    private final RecordatorioCobranzaService service;
    public RecordatorioCobranzaController(RecordatorioCobranzaService service){this.service=service;}
    @GetMapping public RecordatorioCobranzaService.Borrador revisar(@PathVariable Long ventaId){return service.revisar(ventaId);}
    @PostMapping public RecordatorioCobranzaService.Resultado confirmar(@PathVariable Long ventaId,
            @Valid @RequestBody RecordatorioCobranzaService.Solicitud s,@AuthenticationPrincipal Jwt jwt){
        return service.confirmar(ventaId,s,jwt.getClaimAsString("preferred_username"));
    }
    @GetMapping("/historial") public List<RecordatorioCobranzaService.Resultado> historial(@PathVariable Long ventaId){return service.historial(ventaId);}
    @PostMapping("/{id}/confirmar-whatsapp")
    public RecordatorioCobranzaService.Resultado confirmarWhatsapp(@PathVariable Long ventaId,@PathVariable String id,
            @Valid @RequestBody RecordatorioCobranzaService.ConfirmacionWhatsapp s,@AuthenticationPrincipal Jwt jwt){
        return service.confirmarWhatsapp(ventaId,id,s,jwt.getClaimAsString("preferred_username"));
    }
}
