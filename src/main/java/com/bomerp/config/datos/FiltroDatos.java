package com.bomerp.config.datos;

/** Clasifica únicamente marcas explícitas del nombre; no certifica que un registro sea real. */
public enum FiltroDatos {
    TODOS, SIN_MARCA, PRUEBA;
    public static boolean esPrueba(String nombre) {
        return nombre != null && nombre.strip().matches("(?iu)^(\\[prueba\\]|\\[ejemplo\\]|empresa ejemplo(?:\\s|$)|cliente de ejemplo(?:\\s|$)).*");
    }
    public boolean incluye(String nombre) { return this == TODOS || esPrueba(nombre) == (this == PRUEBA); }
}
