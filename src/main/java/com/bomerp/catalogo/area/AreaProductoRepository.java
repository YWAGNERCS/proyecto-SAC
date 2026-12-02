package com.bomerp.catalogo.area;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AreaProductoRepository extends JpaRepository<AreaProducto, Long> {
    List<AreaProducto> findAllByOrderByNombre();
    boolean existsByNombreIgnoreCase(String nombre);
}
