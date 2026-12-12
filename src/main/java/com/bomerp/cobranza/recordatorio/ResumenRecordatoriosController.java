package com.bomerp.cobranza.recordatorio;

import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/cobranza/recordatorios")
public class ResumenRecordatoriosController {
    private final RecordatorioCobranzaService service;
    public ResumenRecordatoriosController(RecordatorioCobranzaService service){this.service=service;}
    @GetMapping
    public List<RecordatorioCobranzaService.Resultado> ultimos(@RequestParam List<Long> ventaIds){
        return service.ultimos(ventaIds);
    }
}
