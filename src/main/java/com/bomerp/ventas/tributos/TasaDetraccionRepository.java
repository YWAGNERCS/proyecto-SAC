package com.bomerp.ventas.tributos;
import com.bomerp.catalogo.producto.entity.ClasificacionDetraccion;
import org.springframework.data.jpa.repository.JpaRepository;
public interface TasaDetraccionRepository extends JpaRepository<TasaDetraccion,ClasificacionDetraccion> {}
