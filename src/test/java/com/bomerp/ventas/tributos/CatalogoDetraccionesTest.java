package com.bomerp.ventas.tributos;

import com.bomerp.catalogo.producto.entity.ClasificacionDetraccion;
import com.bomerp.tributacion.CatalogoDetracciones;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class CatalogoDetraccionesTest {
    @Test void incluyeCodigosActualesSinOfrecerRetiradosNiRegimenesEspecialesComoServicios() {
        var fichas=CatalogoDetracciones.listar();
        assertThat(fichas).hasSize(36).extracting(CatalogoDetracciones.Ficha::codigo).doesNotHaveDuplicates()
            .contains("041","044","045","027","028","002").doesNotContain("006","013","015","018","029","033","038","042","043");
        assertThat(fichas.subList(0,5)).allMatch(CatalogoDetracciones.Ficha::habitualJD);
        assertThat(fichas.stream().filter(CatalogoDetracciones.Ficha::habilitado)).hasSize(11);
        assertThat(fichas.stream().filter(f->!f.habilitado())).allMatch(f->f.clasificacion()==null&&!f.pendiente().isBlank());
        assertThat(fichas).allMatch(f->f.fuente().startsWith("https://")&&!f.regla().isBlank());
        assertThat(fichas.stream().filter(f->f.codigo().equals("028")).findFirst().orElseThrow().tasaLegal()).contains("Monto fijo");
        assertThat(fichas.stream().filter(f->f.codigo().equals("034")).findFirst().orElseThrow().grupo()).contains("Anexo 1");
    }
    @Test void otrosServiciosAdmiteCadaCategoriaNuevaPeroNoConstruccionSinConfirmar() {
        for(var clase:new ClasificacionDetraccion[]{ClasificacionDetraccion.INTERMEDIACION_LABORAL,
                ClasificacionDetraccion.MOVIMIENTO_CARGA,ClasificacionDetraccion.COMISION_MERCANTIL,
                ClasificacionDetraccion.FABRICACION_ENCARGO,ClasificacionDetraccion.TRANSPORTE_PERSONAS,
                ClasificacionDetraccion.BENEFICIO_MINERALES})
            assertThatCode(()->TrabajoContratado.validar(TrabajoContratado.OTRO_SERVICIO,clase)).doesNotThrowAnyException();
        assertThatThrownBy(()->TrabajoContratado.validar(TrabajoContratado.OTRO_SERVICIO,ClasificacionDetraccion.CONSTRUCCION))
                .hasMessageContaining("no coincide");
    }
}
