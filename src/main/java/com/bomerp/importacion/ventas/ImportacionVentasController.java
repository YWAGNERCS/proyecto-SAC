package com.bomerp.importacion.ventas;

import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/admin/ventas/importacion")
public class ImportacionVentasController {
    private final ImportacionVentasService servicio;
    public ImportacionVentasController(ImportacionVentasService servicio){this.servicio=servicio;}
    @GetMapping("/plantilla") public ResponseEntity<byte[]> plantilla(){return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=plantilla_ventas_anteriores_simple.xlsx").body(servicio.plantilla());}
    @PostMapping(value="/revisar",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportacionVentasService.Revision revisar(@RequestParam MultipartFile[] archivos,@RequestParam(defaultValue="[]") String opciones){return servicio.revisar(archivos,servicio.opciones(opciones));}
    @PostMapping(value="/confirmar",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportacionVentasService.Resultado confirmar(@RequestParam MultipartFile[] archivos,@RequestParam String opciones,@RequestParam String huella,@AuthenticationPrincipal Jwt jwt){return servicio.confirmar(archivos,servicio.opciones(opciones),huella,jwt.getClaimAsString("preferred_username"),jwt.getSubject());}
}
