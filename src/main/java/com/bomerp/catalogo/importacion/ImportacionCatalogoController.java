package com.bomerp.catalogo.importacion;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/admin/productos/importacion")
public class ImportacionCatalogoController {
    private final ImportacionCatalogoService servicio;
    public ImportacionCatalogoController(ImportacionCatalogoService servicio){this.servicio=servicio;}
    @GetMapping("/plantilla")
    public ResponseEntity<byte[]> plantilla(){return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
        .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=plantilla_catalogo.xlsx").body(servicio.plantilla());}
    @PostMapping(value="/revisar",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportacionCatalogoService.Revision revisar(@RequestParam MultipartFile archivo){return servicio.revisar(archivo);}
    @PostMapping(value="/confirmar",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportacionCatalogoService.Resultado confirmar(@RequestParam MultipartFile archivo,@RequestParam String huella){return servicio.confirmar(archivo,huella);}
}
