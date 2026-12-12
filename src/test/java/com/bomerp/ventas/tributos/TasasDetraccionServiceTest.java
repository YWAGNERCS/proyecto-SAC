package com.bomerp.ventas.tributos;
import com.bomerp.tributacion.*;
import com.bomerp.catalogo.producto.entity.ClasificacionDetraccion;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class TasasDetraccionServiceTest {
    @Test void validaValoresYConservaVersiones() {
        for(String valor:new String[]{"0","-1","100.01","1.001"})
            assertThatThrownBy(()->TasasDetraccionService.validarPorcentaje(new BigDecimal(valor))).isInstanceOf(IllegalArgumentException.class);
        TasasDetraccionService.validarPorcentaje(new BigDecimal("9.50"));
        var repo=mock(TasaDetraccionRepository.class);
        when(repo.findAll()).thenReturn(List.of());
        when(repo.findById(any())).thenReturn(Optional.empty());
        var servicio=new TasasDetraccionService(repo);
        assertThat(servicio.listar()).hasSize(11);
        assertThat(servicio.porcentaje(ClasificacionDetraccion.CONSTRUCCION)).isEqualByComparingTo("4");
        var cambios=servicio.listar().stream().map(t->new TasasDetraccionService.Cambio(t.clasificacion(),t.porcentaje(),t.version())).toList();
        var existente=new TasaDetraccion();existente.setVersion(2L);
        when(repo.findById(ClasificacionDetraccion.MANTENIMIENTO_REPARACION)).thenReturn(Optional.of(existente));
        assertThatThrownBy(()->servicio.guardar(cambios,"admin")).hasMessageContaining("Recargue");
        verify(repo,never()).save(any());
    }
}
