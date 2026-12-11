package com.bomerp.catalogo.area;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "AREAS_PRODUCTO")
@Getter @Setter
public class AreaProducto {
    @Column(name = "clave_importacion", length = 64, unique = true)
    private String claveImportacion;

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 80)
    private String nombre;
    @PreUpdate
    private void actualizarClaveImportacion() {
        if (claveImportacion != null) claveImportacion = com.bomerp.catalogo.ClaveCatalogo.hash(nombre);
    }
}
