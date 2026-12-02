package com.bomerp.catalogo.area;

import com.bomerp.config.ReglaNegocioException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
public class AreaProductoService {
    private final AreaProductoRepository repository;
    public AreaProductoService(AreaProductoRepository repository) { this.repository = repository; }

    @Transactional(readOnly = true)
    public List<AreaProducto> listar() { return repository.findAllByOrderByNombre(); }

    @Transactional
    public AreaProducto crear(String nombre) {
        String limpio = nombre == null ? "" : nombre.strip().replaceAll("\\s+", " ");
        if (limpio.isBlank() || limpio.length() > 80)
            throw new ReglaNegocioException("Ingrese un nombre de área de hasta 80 caracteres.");
        if (repository.existsByNombreIgnoreCase(limpio))
            throw new ReglaNegocioException("Ya existe un área con ese nombre. Selecciónela en la lista.");
        AreaProducto area = new AreaProducto();
        area.setNombre(limpio);
        try { return repository.saveAndFlush(area); }
        catch (DataIntegrityViolationException e) {
            throw new ReglaNegocioException("Ya existe un área con ese nombre. Recargue la lista para seleccionarla.");
        }
    }
}
