package com.bomerp.catalogo.area;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/areas-producto")
public class AreaProductoController {
    private final AreaProductoService service;
    public AreaProductoController(AreaProductoService service) { this.service = service; }
    public record NuevaArea(@NotBlank @Size(max = 80) String nombre) {}
    @GetMapping public List<AreaProducto> listar() { return service.listar(); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public AreaProducto crear(@Valid @RequestBody NuevaArea datos) { return service.crear(datos.nombre()); }
}
